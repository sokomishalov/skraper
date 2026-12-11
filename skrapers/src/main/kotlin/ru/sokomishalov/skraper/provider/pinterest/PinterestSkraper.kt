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
package ru.sokomishalov.skraper.provider.pinterest

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.buildFullURL
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post

/**
 * Pinterest via the public RSS feeds (posts) and the profile page (info).
 *
 * @author sokomishalov
 */
open class PinterestSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val segments = path.trim('/').split('/').filter { it.isNotBlank() }
        val username = segments.firstOrNull() ?: return@flow
        val board = segments.getOrNull(1)?.takeUnless { it.startsWith("_") }

        // user feed: /<user>/feed.rss, board feed: /<user>/<board>.rss
        val feedPath = if (board == null) "/$username/feed.rss" else "/$username/$board.rss"
        val xml = client.fetchString(HttpRequest(url = BASE_URL.buildFullURL(path = feedPath))) ?: return@flow

        emitBatch(PinterestParser.parsePosts(xml, username)) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val username = path.trim('/').substringBefore('/').ifBlank { null }
        val profilePath = username?.let { "/$it/" } ?: path
        val document = client.fetchDocument(HttpRequest(url = BASE_URL.buildFullURL(path = profilePath)))
        return PinterestParser.parsePageInfo(document, username)
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches(*PINTEREST_DOMAINS)
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Image -> client.fetchOpenGraphMedia(media)
            else -> media
        }
    }

    companion object {
        const val BASE_URL: String = "https://www.pinterest.com"

        // Pinterest's own domains (each redirects to <country>.pinterest.com) and their subdomains: www., ru. ...
        private val PINTEREST_DOMAINS = arrayOf(
            "pinterest.com", "pinterest.at", "pinterest.ca", "pinterest.ch", "pinterest.cl", "pinterest.co.kr",
            "pinterest.co.uk", "pinterest.com.au", "pinterest.com.mx", "pinterest.de", "pinterest.dk", "pinterest.es",
            "pinterest.fr", "pinterest.ie", "pinterest.it", "pinterest.jp", "pinterest.nz", "pinterest.ph",
            "pinterest.pt", "pinterest.ru", "pinterest.se",
        )
    }
}
