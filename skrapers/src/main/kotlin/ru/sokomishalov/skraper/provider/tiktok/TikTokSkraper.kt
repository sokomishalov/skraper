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
package ru.sokomishalov.skraper.provider.tiktok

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


class TikTokSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val username = path.toUsername()
        if (username.isEmpty()) return@flow
        emitBatch(TikTokParser.parsePosts(fetchEmbed(username), username)) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val username = path.toUsername()
        if (username.isEmpty()) return null
        return TikTokParser.parsePageInfo(fetchEmbed(username), username)
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("tiktok.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            // direct CDN urls (embed playAddr) are already resolved; only tiktok.com pages are opened
            is Video -> if (supports(media.url)) client.fetchOpenGraphMedia(media, HttpRequest(url = media.url, headers = HEADERS)) else media
            else -> media
        }
    }

    private suspend fun fetchEmbed(username: String): Document? {
        return client.fetchDocument(
            HttpRequest(
                url = "$WEB_URL/embed/@$username",
                headers = HEADERS
            )
        )
    }

    private fun String.toUsername(): String {
        val clean = substringBefore("?").trim('/')
        return if (clean.startsWith("@")) clean.removePrefix("@").substringBefore("/") else ""
    }

    companion object {
        const val BASE_URL: String = "https://tiktok.com"
        internal const val WEB_URL: String = "https://www.tiktok.com"
        private val HEADERS = mapOf(
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            "Accept-Language" to "en-US,en;q=0.9",
        )
    }
}
