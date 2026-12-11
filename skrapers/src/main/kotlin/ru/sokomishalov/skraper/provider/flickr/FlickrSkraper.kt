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
package ru.sokomishalov.skraper.provider.flickr

import com.fasterxml.jackson.databind.JsonNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchJson
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.cache.withRetryOnStale
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*
import java.net.URLEncoder
import java.time.Duration


/**
 * @author sokomishalov
 */
open class FlickrSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val isTagPath = path.contains("/tags/")

        val photos = if (isTagPath) {
            val tag = path.substringAfter("/tags/").substringBefore("/")
            searchPhotos(tag)
        } else {
            val username = path.removePrefix("/photos/").substringBefore("/")
            val nsid = lookupUserId(username) ?: return@flow
            getUserPhotos(nsid)
        }

        emitBatch(FlickrParser.parsePosts(photos)) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val username = path.removePrefix("/people/").removePrefix("/photos/").substringBefore("/")
        val nsid = lookupUserId(username) ?: return null

        return FlickrParser.parsePageInfo(getPersonInfo(nsid))
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("flickr.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Image -> {
                val photoId = media.url.trimEnd('/').substringAfterLast("/")
                // the api (site key, sizes) may fail: the photo page's open graph image is the fallback
                val sizes = try {
                    apiRequest(
                        method = "flickr.photos.getSizes",
                        params = mapOf("photo_id" to photoId)
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                FlickrParser.parseBestSize(sizes, media) ?: client.fetchOpenGraphMedia(media)
            }
            else -> media
        }
    }

    private suspend fun lookupUserId(username: String): String? {
        return FlickrParser.parseUserId(
            apiRequest(
                method = "flickr.urls.lookupUser",
                params = mapOf("url" to "https://www.flickr.com/photos/$username")
            )
        )
    }

    private suspend fun getUserPhotos(nsid: String): JsonNode? {
        return apiRequest(
            method = "flickr.people.getPhotos",
            params = mapOf(
                "user_id" to nsid,
                "extras" to PHOTO_EXTRAS
            )
        )
    }

    private suspend fun searchPhotos(tag: String): JsonNode? {
        return apiRequest(
            method = "flickr.photos.search",
            params = mapOf(
                "tags" to tag,
                "extras" to PHOTO_EXTRAS
            )
        )
    }

    private suspend fun getPersonInfo(nsid: String): JsonNode? {
        return apiRequest(
            method = "flickr.people.getInfo",
            params = mapOf("user_id" to nsid)
        )
    }

    private suspend fun apiRequest(method: String, params: Map<String, String>): JsonNode? {
        return SITE_KEYS.withRetryOnStale(SITE_KEY, loader = { fetchSiteKey() }) { key ->
            val queryParams = mapOf(
                "method" to method,
                "format" to "json",
                "nojsoncallback" to "1",
                "hermes" to "1",
                "hermesClient" to "1",
                "api_key" to key,
            ) + params

            val url = API_BASE_URL + "?" + queryParams.entries.joinToString("&") {
                "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
            }
            client.fetchJson(HttpRequest(url = url, headers = API_HEADERS))
                ?.also { check(!FlickrParser.isInvalidKey(it)) { "Flickr site key rejected" } }
        }
    }

    private suspend fun fetchSiteKey(): String {
        val html = client.fetchString(HttpRequest(url = "$WEB_URL/explore", headers = API_HEADERS))
        return FlickrParser.parseSiteKey(html) ?: error("Flickr site key not found")
    }

    companion object {
        const val BASE_URL: String = "https://flickr.com"
        const val API_BASE_URL: String = "https://api.flickr.com/services/rest"
        @Deprecated("Flickr rejects this key; the skraper discovers the site key at runtime")
        const val API_KEY: String = "720a980e589d79f6eed5691cfcee3f34"
        const val PHOTO_EXTRAS: String = "description,date_upload,views,url_l,url_m,url_s,count_faves,count_comments"

        private const val WEB_URL = "https://www.flickr.com"
        private const val USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private val API_HEADERS = mapOf("User-Agent" to USER_AGENT, "Accept-Language" to "en-US")

        // flickr.com pages embed a rotating public "site key" (valid ~1h); the REST API accepts it with hermes=1&hermesClient=1
        private const val SITE_KEY = "site"
        private val SITE_KEYS = ExpiringCache<String, String>(ttl = Duration.ofMinutes(30))
    }
}
