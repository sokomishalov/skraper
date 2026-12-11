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
package ru.sokomishalov.skraper.provider.pikabu

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.internal.consts.WIN_1251_ENCODING
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*

open class PikabuSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        (1..Int.MAX_VALUE).forEach { page ->
            val document = getPage(path = path, page = page)

            if (!PikabuParser.hasArticles(document)) return@flow

            emitBatch(PikabuParser.parsePosts(document)) { this }
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return PikabuParser.parsePageInfo(getPage(path = path), isCommunity = path.contains("community"))
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("pikabu.ru")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> {
                val page = client.fetchDocument(
                    request = HttpRequest(url = media.url),
                    charset = WIN_1251_ENCODING,
                )
                PikabuParser.parseVideo(page) ?: media
            }
            else -> client.fetchOpenGraphMedia(media)
        }
    }

    private suspend fun getPage(path: String, page: Int = 1): Document? {
        return client.fetchDocument(
            request = HttpRequest(url = BASE_URL.buildFullURL(path = path, queryParams = mapOf("page" to page))),
            charset = WIN_1251_ENCODING,
        )
    }

    companion object {
        const val BASE_URL: String = "https://pikabu.ru"
    }
}