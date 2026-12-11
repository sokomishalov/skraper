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
package ru.sokomishalov.skraper.provider.dzen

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
 * Dzen (dzen.ru) channels through the anonymous `api/v3/launcher/export` feed (the html pages bounce through Yandex SSO).
 * The next pages are the ready `more.link` urls; the `zencookie`/`yandexuid` cookies of the first response are sent back with them.
 * Video can not be resolved without a session, so [resolve] returns the media unchanged and posts carry the cover image.
 *
 * Paths are `/<slug>` or `/id/<id>`.
 *
 * @author sokomishalov
 */
open class DzenSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        var cookie: String? = null
        var url: String? = DzenParser.exportUrl(path)
        val seen = mutableSetOf<String>()
        while (url != null && seen.add(url)) {
            val response = runCatching { client.request(HttpRequest(url = url!!, headers = headers(cookie))) }.getOrNull() ?: break
            if (cookie == null) cookie = cookieHeader(response.cookies)
            val json = response.body?.toString(Charsets.UTF_8) ?: break
            val posts = DzenParser.parsePosts(json)
            emitBatch(posts) { this }
            url = DzenParser.parseNextLink(json)?.takeIf { posts.isNotEmpty() }
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val response = runCatching { client.request(HttpRequest(url = DzenParser.exportUrl(path))) }.getOrNull() ?: return null
        return response.body?.toString(Charsets.UTF_8)?.let { DzenParser.parseChannelInfo(it) }
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull()?.removePrefix("www.") ?: return false
        return host == "dzen.ru" || host == "zen.yandex.ru"
    }

    override suspend fun resolve(media: Media): Media = media

    private fun headers(cookie: String?): Map<String, String> {
        return if (cookie.isNullOrBlank()) DEFAULT_HEADERS else DEFAULT_HEADERS + ("Cookie" to cookie)
    }

    private fun cookieHeader(cookies: Map<String, String>): String? {
        return cookies.filterKeys { it in COOKIES }.entries.joinToString("; ") { "${it.key}=${it.value}" }.takeIf { it.isNotBlank() }
    }

    companion object {
        private val COOKIES = setOf("zencookie", "yandexuid")
    }
}
