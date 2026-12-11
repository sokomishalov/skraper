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
package ru.sokomishalov.skraper.provider.facebook

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.consts.ACCEPT_LANGUAGE_HEADER
import ru.sokomishalov.skraper.internal.consts.DEFAULT_ACCEPT_LANGUAGE_HEADER
import ru.sokomishalov.skraper.internal.consts.USER_AGENT_HEADER
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.buildFullURL

/**
 * Facebook via the logged-out public page html (`https://www.facebook.com/<page>`).
 *
 * Facebook serves a logged-out visitor only the page header and the latest story, so [getPosts] yields
 * at most that one post. Pagination would need Facebook's anonymous GraphQL feed endpoint, whose doc id
 * and tokens are not verified, so it is intentionally not implemented.
 *
 * Post extraction takes the text from each story anchor (`post_id` + `creation_time`) up to the next
 * different story, so it relies on that relay-store ordering. Page info parses English-locale phrases
 * ("followers", "talking about this."), hence the `Accept-Language: en-US` header.
 *
 * @author sokomishalov
 */
open class FacebookSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val html = fetchPage(path) ?: return@flow
        emitBatch(FacebookParser.parsePosts(html)) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return fetchPage(path)?.let { FacebookParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        return arrayOf("facebook.com", "fb.watch").any { it in url.host }
    }

    override suspend fun resolve(media: Media): Media {
        return client.fetchOpenGraphMedia(media, HttpRequest(url = media.url, headers = NAVIGATION_HEADERS))
    }

    private suspend fun fetchPage(path: String): String? {
        val pagePath = path.substringBefore("/posts")
        return client.fetchString(HttpRequest(url = WWW_BASE_URL.buildFullURL(path = pagePath), headers = NAVIGATION_HEADERS))
    }

    companion object {
        const val BASE_URL = "https://facebook.com"
        @Deprecated("The mobile site is no longer used; pages are read from www.facebook.com")
        const val MOBILE_BASE_URL = "https://m.facebook.com"
        const val USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        private const val WWW_BASE_URL = "https://www.facebook.com"

        // The logged-out page is only served for a full browser navigation request.
        private val NAVIGATION_HEADERS = mapOf(
            USER_AGENT_HEADER to USER_AGENT,
            ACCEPT_LANGUAGE_HEADER to DEFAULT_ACCEPT_LANGUAGE_HEADER,
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
            "Upgrade-Insecure-Requests" to "1",
        )
    }
}
