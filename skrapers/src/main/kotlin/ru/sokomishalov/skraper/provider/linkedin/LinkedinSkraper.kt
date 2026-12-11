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
package ru.sokomishalov.skraper.provider.linkedin

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.consts.DEFAULT_HEADERS
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post

/**
 * LinkedIn: public company (`/company/<slug>`) and profile (`/in/<user>`) pages, parsed from the JSON-LD `@graph`
 * and og tags. The page is only served with an HTML `Accept` header. No pagination: only what the public page shows.
 * LinkedIn may answer with an auth wall (HTTP 999 or a login page); that is treated as "no data"
 * (empty flow / null page info), not as an error.
 *
 * @author sokomishalov
 */
open class LinkedinSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val target = LinkedinParser.parseTarget(path) ?: return@flow
        val posts = fetchPage(target)?.let(LinkedinParser::parsePosts).orEmpty()
        emitBatch(posts) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val target = LinkedinParser.parseTarget(path) ?: return null
        return fetchPage(target)?.let(LinkedinParser::parsePageInfo)
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull() ?: return false
        return host == "linkedin.com" || host.endsWith(".linkedin.com")
    }

    override suspend fun resolve(media: Media): Media = media

    private suspend fun fetchPage(target: LinkedinParser.Target): String? {
        val response = runCatching { client.request(HttpRequest(url = target.url, headers = HEADERS)) }.getOrNull()
        return response?.takeIf { it.status in 200..299 }?.body?.toString(Charsets.UTF_8)
    }

    companion object {
        private val HEADERS = DEFAULT_HEADERS + mapOf(
            "User-Agent" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        )
    }
}
