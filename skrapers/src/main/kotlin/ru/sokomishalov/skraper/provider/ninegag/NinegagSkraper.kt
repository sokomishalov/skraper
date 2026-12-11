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
package ru.sokomishalov.skraper.provider.ninegag

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*


/**
 * @author sokomishalov
 */
open class NinegagSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        var nextPath = path
        val seenCursors = mutableSetOf<String>()
        while (true) {
            val page = getUserPage(path = nextPath)

            val posts = NinegagParser.parsePosts(page)
            if (posts.isEmpty()) break

            emitBatch(posts) { this }

            // no cursor: last page (an empty query would fetch the first page again); a cursor seen before: same pages again
            val cursor = NinegagParser.parseNextCursor(page).takeIf { it.isNotBlank() && seenCursors.add(it) } ?: break
            nextPath = "${path.substringBefore("?")}?$cursor"
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return NinegagParser.parsePageInfo(getUserPage(path = path))
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("9gag.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> {
                val page = client.fetchDocument(HttpRequest(media.url))
                NinegagParser.parseVideo(page) ?: media
            }
            else -> client.fetchOpenGraphMedia(media)
        }
    }

    private suspend fun getUserPage(path: String): Document? {
        return client.fetchDocument(HttpRequest(url = BASE_URL.buildFullURL(path = path)))
    }

    companion object {
        const val BASE_URL: String = "https://9gag.com"
    }
}