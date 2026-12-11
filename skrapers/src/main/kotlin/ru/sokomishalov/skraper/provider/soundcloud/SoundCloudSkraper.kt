/*
 * Copyright (c) 2019-present Mikhael Sokolov
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package ru.sokomishalov.skraper.provider.soundcloud

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.cache.withRetryOnStale
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import java.net.URLEncoder
import java.time.Duration

/**
 * SoundCloud users through the anonymous api-v2.
 *
 * The api needs a `client_id` which is not a secret but rotates: it is discovered from the javascript bundles of the web app,
 * cached for 12 hours and rediscovered once when an api call fails (401/403 or any other non-cancellation failure, via the shared retry-on-stale helper).
 *
 * Paths are `/<user>` (or a full soundcloud url of the user or of one of his tracks).
 * [resolve] turns an [Audio] with a track url into its progressive mp3 (or hls) stream url; `SNIP` tracks stream a 30 seconds preview.
 *
 * @author sokomishalov
 */
open class SoundCloudSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    private val clientIds = ExpiringCache<String, String>(ttl = CLIENT_ID_TTL)

    override fun getPosts(path: String): Flow<Post> = flow {
        val userId = resolveUserJson(path)?.let { SoundCloudParser.parseUserId(it) } ?: return@flow
        var url: String? = "$API_URL/users/$userId/tracks?limit=$PAGE_SIZE&linked_partitioning=1"
        val seen = mutableSetOf<String>()
        while (url != null && seen.add(url)) {
            val json = api(url) ?: break
            val posts = SoundCloudParser.parseTracks(json)
            emitBatch(posts) { this }
            url = SoundCloudParser.parseNextHref(json)?.takeIf { posts.isNotEmpty() }
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return resolveUserJson(path)?.let { SoundCloudParser.parseUser(it) }
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull()?.removePrefix("www.")?.removePrefix("m.") ?: return false
        return host == "soundcloud.com"
    }

    override suspend fun resolve(media: Media): Media {
        if (media !is Audio) return media
        return try {
            val track = api("$API_URL/resolve?url=${media.url.enc()}") ?: return media
            val source = SoundCloudParser.parseStreamSource(track) ?: return media
            val streamUrl = source.trackAuthorization?.let { "${source.transcodingUrl}?track_authorization=${it.enc()}" } ?: source.transcodingUrl
            val stream = api(streamUrl) ?: return media
            SoundCloudParser.parseStreamUrl(stream)?.let { media.copy(url = it) } ?: media
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            media
        }
    }

    private suspend fun resolveUserJson(path: String): String? {
        return api("$API_URL/resolve?url=${SoundCloudParser.profileUrl(path).enc()}")
    }

    /**
     * GET of an api url with the cached `client_id` appended; 401/403 (or any other failure) drop the id, rediscover it and repeat the request once.
     * Other non-2xx statuses give `null`.
     */
    private suspend fun api(url: String): String? {
        return clientIds.withRetryOnStale(CLIENT_ID_KEY, ::discoverClientId) { clientId ->
            val separator = if ('?' in url) '&' else '?'
            val fullUrl = "$url${separator}client_id=$clientId"
            val response = client.request(HttpRequest(url = fullUrl))
            if (response.status == 401 || response.status == 403) throw HttpStatusException(response.status, url)
            response.body?.takeIf { response.status in 200..299 }?.toString(Charsets.UTF_8)
        }
    }

    /** `client_id:"..."` sits in one of the bundles referenced by the home page. */
    private suspend fun discoverClientId(): String {
        val home = client.request(HttpRequest(url = "$WEB_URL/")).body?.toString(Charsets.UTF_8).orEmpty()
        // the id lives in the later bundles: try them first
        for (script in SoundCloudParser.parseScriptUrls(home).asReversed()) {
            try {
                val body = client.request(HttpRequest(url = script)).body?.toString(Charsets.UTF_8) ?: continue
                SoundCloudParser.parseClientId(body)?.let { return it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
        }
        error("SoundCloud client_id was not found in the web app bundles")
    }

    private fun String.enc(): String = URLEncoder.encode(this, "UTF-8")

    companion object {
        private const val WEB_URL = SoundCloudParser.WEB_URL
        private const val API_URL = "https://api-v2.soundcloud.com"
        private const val CLIENT_ID_KEY = "client_id"
        private const val PAGE_SIZE = 50
        private val CLIENT_ID_TTL: Duration = Duration.ofHours(12)
    }
}
