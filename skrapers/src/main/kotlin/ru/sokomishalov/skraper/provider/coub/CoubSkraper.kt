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
package ru.sokomishalov.skraper.provider.coub

import com.fasterxml.jackson.databind.JsonNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.*
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*

class CoubSkraper(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val username = path.removePrefix("/").substringBefore("/")

        (1..Int.MAX_VALUE).forEach { page ->
            val posts = fetchPosts(username, page)
            val coubs = CoubParser.parsePosts(posts).ifEmpty { return@flow }

            emitBatch(coubs) { this }
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return CoubParser.parsePageInfo(fetchChannel(path.removePrefix("/").substringBefore("/")))
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("coub.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> resolveDirectVideo(media) ?: client.fetchOpenGraphMedia(media)
            else -> media
        }
    }

    /**
     * The coub JSON links the CDN file directly; the og:video share render (`tg.coub.com/media/share`) is generated
     * on demand and takes more than a minute, so it is only the fallback.
     */
    private suspend fun resolveDirectVideo(media: Video): Video? {
        val permalink = media.url.substringBefore("?").trimEnd('/').substringAfterLast("/view/", "").substringBefore("/")
            .takeIf { it.isNotBlank() } ?: return null
        val video = try {
            CoubParser.parseVideo(client.fetchJson(HttpRequest(url = BASE_URL.buildFullURL(path = "/api/v2/coubs/$permalink"))))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } ?: return null
        return media.copy(url = video.url, aspectRatio = video.aspectRatio ?: media.aspectRatio, duration = video.duration ?: media.duration, thumbnail = video.thumbnail ?: media.thumbnail)
    }

    private suspend fun fetchChannel(username: String): JsonNode? {
        return client.fetchJson(HttpRequest(url = BASE_URL.buildFullURL(path = "/api/v2/channels/$username")))
    }

    private suspend fun fetchPosts(username: String, page: Int): JsonNode? {
        return client.fetchJson(
            HttpRequest(
                url = BASE_URL.buildFullURL(
                    path = "/api/v2/timeline/channel/$username",
                    queryParams = mapOf(
                        "order_by" to "newest",
                        "page" to page.toString(),
                        "scope" to "all",
                        "permalink" to username
                    )
                ),
            )
        )
    }

    companion object {
        const val BASE_URL = "https://coub.com"
    }
}