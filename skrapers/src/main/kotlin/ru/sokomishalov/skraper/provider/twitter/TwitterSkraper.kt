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
package ru.sokomishalov.skraper.provider.twitter

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.internal.consts.ACCEPT_LANGUAGE_HEADER
import ru.sokomishalov.skraper.internal.consts.DEFAULT_ACCEPT_LANGUAGE_HEADER
import ru.sokomishalov.skraper.internal.consts.USER_AGENT_HEADER
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.jsoup.extractOpenGraphMedia
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.model.buildFullURL


/**
 * X (Twitter) without login: the logged-out `x.com/<user>` page server-renders the latest ~5 tweets
 * (plus the pinned one) and the profile, so there is no pagination.
 *
 * @author sokomishalov
 */
open class TwitterSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val page = fetchPage(path = path) ?: return@flow
        emitBatch(TwitterParser.parsePosts(page, path.username())) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return TwitterParser.parsePageInfo(fetchPage(path = path), path.username())
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull() ?: return false
        return SUPPORTED_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    /** Never throws for an unreachable, deleted, protected or blocked tweet: the media comes back unchanged (spec 7.7). */
    override suspend fun resolve(media: Media): Media {
        if (media.url.isTwimg()) return media
        return try {
            when (media) {
                is Image -> fetchStatusPage(media.url)?.extractOpenGraphMedia(media) ?: media
                is Video -> resolveVideo(media)
                else -> media
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            media
        }
    }

    /** Status pages server-render the tweet with its `video_info`. */
    private suspend fun resolveVideo(media: Video): Media {
        val tweetId = media.url.substringAfter("/status/", "").substringBefore('/').substringBefore('?')
        if (tweetId.isBlank()) return media
        return TwitterParser.parsePosts(fetchStatusPage(media.url))
            .firstOrNull { it.id == tweetId }
            ?.media
            ?.filterIsInstance<Video>()
            ?.firstOrNull { it.url.isTwimg() }
            ?: media
    }

    /** Null on non-2xx: X's error page carries a generic og:image that must not be taken for the tweet's media. */
    private suspend fun fetchStatusPage(url: String): Document? {
        val response = client.request(HttpRequest(url = url, headers = HEADERS))
        if (response.status !in 200..299) return null
        return response.body?.let { Jsoup.parse(it.toString(Charsets.UTF_8), url) }
    }

    private suspend fun fetchPage(path: String): Document? {
        return client.fetchDocument(HttpRequest(url = BASE_URL.buildFullURL(path = path), headers = HEADERS))
    }

    private fun String.username(): String? = trim('/').substringBefore('/').substringBefore('?').ifBlank { null }

    private fun String.isTwimg(): Boolean = runCatching { host.endsWith("twimg.com") }.getOrDefault(false)

    companion object {
        const val BASE_URL: String = "https://x.com"

        @Deprecated("The guest-token API is gone; the provider reads the logged-out x.com SSR page instead.")
        const val API_BASE_URL: String = "https://api.twitter.com"

        /** x.com answers 403 to bot user agents, so a browser one is used. */
        const val USER_AGENT: String = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private val SUPPORTED_HOSTS = listOf("x.com", "twitter.com", "t.co")
        private val HEADERS = mapOf(USER_AGENT_HEADER to USER_AGENT, ACCEPT_LANGUAGE_HEADER to DEFAULT_ACCEPT_LANGUAGE_HEADER)
    }
}
