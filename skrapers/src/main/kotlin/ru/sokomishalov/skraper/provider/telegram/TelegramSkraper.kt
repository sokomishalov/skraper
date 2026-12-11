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
@file:Suppress(
    "DuplicatedCode"
)

package ru.sokomishalov.skraper.provider.telegram

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.path
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*

/**
 * @author sokomishalov
 */
open class TelegramSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val fixedPath = if (path.startsWith("/s/")) path else "/s$path"
        var nextPath = fixedPath
        while (true) {
            val document = fetchDocument(nextPath)

            val cursorId = nextPath.substringAfterLast("/").toLongOrNull()
            val nextCursor = TelegramParser.parseNextCursor(document, cursorId) ?: break
            val nextCursorId = nextCursor.substringAfterLast("/").toLongOrNull()

            // the oldest post is normally the next cursor (emitted with the next page); when it does not move back
            // (start of the channel, or an unreadable id) it is the last post: emit it now and stop
            if (nextCursorId == null || (cursorId != null && nextCursorId >= cursorId)) {
                emitBatch(TelegramParser.parsePosts(document, cursorId, includeCursor = true)) { this }
                break
            }

            emitBatch(TelegramParser.parsePosts(document, cursorId)) { this }

            nextPath = "/s$nextCursor"
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val fixedPath = if (path.startsWith("/s/")) path.removePrefix("/s") else path
        val document = fetchDocument(fixedPath)

        return TelegramParser.parsePageInfo(document)
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches(*HOSTS)
    }

    override suspend fun resolve(media: Media): Media {
        return when {
            media.url.urlHostMatches(*HOSTS) -> {
                val path = media.url.path.removePrefix("/s")
                val posts = getPosts(path)
                posts.firstOrNull { it.id == path }?.media?.firstOrNull() ?: media
            }
            else -> media
        }
    }

    private suspend fun fetchDocument(path: String): Document? {
        return client.fetchDocument(HttpRequest(url = BASE_URL.buildFullURL(path)))
    }

    companion object {
        const val BASE_URL: String = "https://t.me"
        private val HOSTS = arrayOf("t.me", "telegram.me")
    }
}