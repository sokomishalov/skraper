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
package ru.sokomishalov.skraper.provider.bluesky

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostOrNull
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.buildFullURL

/**
 * Bluesky via the anonymous AppView API: `public.api.bsky.app` for profiles and author feeds,
 * `api.bsky.app` for hashtag search (`public.api` answers 403 there).
 * User posts are the account's own top-level posts only: replies are excluded by the request (`posts_no_replies`), reposts are skipped.
 * Paths: `/profile/<handle>` and `/hashtag/<tag>`. Video media is an HLS playlist (m3u8).
 *
 * @author sokomishalov
 */
open class BlueskySkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val segments = path.trim('/').split('/').filter { it.isNotBlank() }
        val value = segments.getOrNull(1) ?: return@flow
        val (host, endpoint, params) = when (segments.first()) {
            "hashtag" -> Triple(SEARCH_API_URL, "app.bsky.feed.searchPosts", mapOf("q" to "#$value", "sort" to "latest"))
            "profile" -> Triple(PUBLIC_API_URL, "app.bsky.feed.getAuthorFeed", mapOf("actor" to value, "filter" to "posts_no_replies"))
            else -> return@flow
        }

        var cursor: String? = null
        val seenCursors = mutableSetOf<String>()
        do {
            val url = host.buildFullURL(
                path = "/xrpc/$endpoint",
                queryParams = params + mapOf("limit" to PAGE_SIZE, "cursor" to cursor)
            )
            val json = client.fetchString(HttpRequest(url = url)) ?: break
            emitBatch(BlueskyParser.parsePosts(json)) { this }
            // a page may hold only reposts (skipped), so paginate on the cursor, not on emitted posts
            cursor = BlueskyParser.parseCursor(json)?.takeIf { seenCursors.add(it) }
        } while (cursor != null)
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val segments = path.trim('/').split('/')
        val handle = when {
            segments.firstOrNull() == "profile" -> segments.getOrNull(1)
            segments.size == 1 && segments.first() !in setOf("hashtag", "profile") -> segments.first()
            else -> null
        }?.takeIf { it.isNotBlank() } ?: return null
        val url = PUBLIC_API_URL.buildFullURL(path = "/xrpc/app.bsky.actor.getProfile", queryParams = mapOf("actor" to handle))
        return client.fetchString(HttpRequest(url = url))?.let { BlueskyParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        return url.urlHostOrNull() in HOSTS
    }

    override suspend fun resolve(media: Media): Media = media

    companion object {
        private const val PUBLIC_API_URL: String = "https://public.api.bsky.app"
        private const val SEARCH_API_URL: String = "https://api.bsky.app"
        private val HOSTS = setOf("bsky.app", "www.bsky.app")
        private const val PAGE_SIZE: Int = 100
    }
}
