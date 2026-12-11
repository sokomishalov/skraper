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
@file:Suppress("MemberVisibilityCanBePrivate")

package ru.sokomishalov.skraper.provider.reddit

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchJson
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.internal.consts.DEFAULT_POSTS_BATCH
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.path
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*

open class RedditSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        var nextPage: String? = null
        val seenCursors = mutableSetOf<String>()

        while (true) {
            val response = client.fetchJson(
                HttpRequest(
                    url = BASE_URL.buildFullURL(
                        path = "${path.removeSuffix("/")}.json",
                        queryParams = mapOf("limit" to DEFAULT_POSTS_BATCH, "after" to nextPage)
                    ),
                    headers = HEADERS
                )
            )

            val posts = RedditParser.parsePosts(response)

            if (posts.isEmpty()) break

            emitBatch(posts) { this }

            // no cursor: end of the listing; a cursor seen before would refetch the same pages
            nextPage = RedditParser.parseNextCursor(response)?.takeIf { seenCursors.add(it) } ?: break
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val response = client.fetchJson(
            HttpRequest(
                url = BASE_URL.buildFullURL(path = "${path.removeSuffix("/")}/about.json"),
                headers = HEADERS
            )
        )

        val isUser = path.removePrefix("/").startsWith("u")

        return RedditParser.parsePageInfo(response, isUser)
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("reddit.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Image -> client.fetchOpenGraphMedia(media)
            is Video -> {
                getPosts(path = media.url.path)
                    .firstOrNull()
                    ?.media
                    ?.firstOrNull()
                    ?: media
            }
            else -> media
        }
    }

    companion object {
        const val BASE_URL: String = "https://reddit.com"
        private val HEADERS = mapOf(
            "User-Agent" to "skraper:skraper:v0.13 (by /u/sokomishalov)"
        )
    }
}