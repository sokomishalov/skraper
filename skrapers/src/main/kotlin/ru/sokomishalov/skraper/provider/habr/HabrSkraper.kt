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
package ru.sokomishalov.skraper.provider.habr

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

/**
 * Habr: article lists come from the `window.__PINIA_STATE__` of the server rendered hub/user pages
 * (`page<N>/` pagination up to `pagesCount`), page info from the `/kek/v2` JSON API.
 * Paths: `/ru/hubs/<hub>/articles/`, `/ru/users/<login>/articles/` (also `/publications/articles/`).
 * Habr RSS urls (`/rss/`) are not claimed here, [ru.sokomishalov.skraper.provider.rss.RssSkraper] handles them.
 *
 * @author sokomishalov
 */
open class HabrSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val target = HabrParser.parseTarget(path) ?: return@flow
        var page = 1
        var pages = Int.MAX_VALUE
        while (page <= pages) {
            val html = client.fetchString(HttpRequest(url = listUrl(target, page))) ?: break
            val posts = HabrParser.parsePosts(html)
            if (posts.isEmpty()) break
            emitBatch(posts) { this }
            pages = HabrParser.parsePagesCount(html) ?: break
            page++
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val target = HabrParser.parseTarget(path) ?: return null
        return when (target.kind) {
            HabrParser.Kind.HUB -> client.fetchString(HttpRequest(url = "$API_URL/hubs/${target.name}/profile?fl=ru&hl=ru"))?.let(HabrParser::parseHubInfo)
            HabrParser.Kind.USER -> client.fetchString(HttpRequest(url = "$API_URL/users/${target.name}/card?fl=ru&hl=ru"))?.let(HabrParser::parseUserInfo)
        }
    }

    override fun supports(url: String): Boolean {
        return url.urlHostOrNull() in HOSTS && "rss" !in url.substringBefore('?').substringAfter("://").split('/').drop(1)
    }

    override suspend fun resolve(media: Media): Media = media

    private fun listUrl(target: HabrParser.Target, page: Int): String {
        val section = if (target.kind == HabrParser.Kind.HUB) "hubs" else "users"
        val pageSuffix = if (page > 1) "page$page/" else ""
        return "${HabrParser.WEB_URL}/ru/$section/${target.name}/articles/$pageSuffix"
    }

    companion object {
        private const val API_URL: String = "https://habr.com/kek/v2"
        // exact list: other habr.com subdomains (qna, career, freelance) are different products
        private val HOSTS = setOf("habr.com", "www.habr.com")
    }
}
