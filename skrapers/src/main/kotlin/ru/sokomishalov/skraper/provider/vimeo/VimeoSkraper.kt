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
package ru.sokomishalov.skraper.provider.vimeo

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchJson
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.consts.DEFAULT_HEADERS
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.model.buildFullURL

/**
 * Vimeo via the public RSS feeds (posts), the profile page (info) and the player config (media).
 *
 * Supported paths: `/channels/<channel>`, `/<user>`.
 *
 * @author sokomishalov
 */
open class VimeoSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val segments = path.substringBefore('?').trim('/').split('/').filter { it.isNotBlank() }
        if (segments.firstOrNull() == "categories") return@flow // categories need the api.vimeo.com JWT flow, which is no longer anonymous
        val isChannel = segments.firstOrNull() == "channels"
        val owner = (if (isChannel) segments.getOrNull(1) else segments.firstOrNull()) ?: return@flow
        val feedPath = if (isChannel) "/channels/$owner/videos/rss" else "/$owner/videos/rss"

        val xml = client.fetchString(HttpRequest(url = BASE_URL.buildFullURL(path = feedPath), headers = BROWSER_HEADERS)) ?: return@flow
        emitBatch(VimeoParser.parsePosts(xml, username = owner.takeUnless { isChannel })) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val document = client.fetchDocument(HttpRequest(url = BASE_URL.buildFullURL(path = path), headers = BROWSER_HEADERS))
        return VimeoParser.parsePageInfo(document)
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("vimeo.com")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> {
                val videoId = media.url.substringBefore("?").trimEnd('/').substringAfterLast("/")
                val config = client.fetchJson(HttpRequest(
                    url = "$PLAYER_BASE_URL/video/$videoId/config",
                    headers = BROWSER_HEADERS + mapOf("Referer" to "$BASE_URL/")
                )) ?: return media
                VimeoParser.resolveVideo(media, config)
            }

            else -> media
        }
    }

    companion object {
        const val BASE_URL: String = "https://vimeo.com"

        @Deprecated("The anonymous api.vimeo.com flow is no longer used")
        const val API_BASE_URL: String = "https://api.vimeo.com/"
        const val PLAYER_BASE_URL: String = "https://player.vimeo.com"

        private val BROWSER_HEADERS = DEFAULT_HEADERS + mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Upgrade-Insecure-Requests" to "1",
        )
    }
}
