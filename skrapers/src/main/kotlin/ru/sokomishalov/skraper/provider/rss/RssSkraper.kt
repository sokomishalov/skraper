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
package ru.sokomishalov.skraper.provider.rss

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.UrlSkraper
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import java.net.URL

/**
 * Generic RSS 2.0 / Atom feed reader. Register it after every host-specific provider:
 * [supports] only looks at the shape of the url path.
 *
 * @param baseUrl prefix for the path-based [Skraper.getPosts] / [Skraper.getPageInfo]
 * @author sokomishalov
 */
open class RssSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client,
    private val baseUrl: String = ""
) : UrlSkraper {

    override fun getPosts(path: String): Flow<Post> = getPostsByUrl(absolute(path))

    override suspend fun getPageInfo(path: String): PageInfo? = getPageInfoByUrl(absolute(path))

    override fun getPostsByUrl(url: String): Flow<Post> = flow {
        val xml = client.fetchString(HttpRequest(url = url)) ?: return@flow
        emitBatch(RssParser.parsePosts(xml)) { this }
    }

    override suspend fun getPageInfoByUrl(url: String): PageInfo? {
        val xml = client.fetchString(HttpRequest(url = url)) ?: return null
        return RssParser.parsePageInfo(xml, url)
    }

    override fun supports(url: String): Boolean = url.isFeedUrl()

    override suspend fun resolve(media: Media): Media = media

    private fun absolute(path: String): String = if (path.startsWith("http")) path else baseUrl.trimEnd('/') + "/" + path.trimStart('/')
}

private val FEED_SUFFIXES = listOf(".rss", ".xml", ".atom", "/feed", "/feed/", "/rss", "/rss/")

/**
 * True when the path of this url has a feed shape (`.rss`, `.xml`, `.atom`, `/feed`, `/rss`, `/rss/...`).
 * [RssSkraper] claims such urls; domain-less providers registered before it (Mastodon) and hosts whose feed
 * the generic reader handles better (Hacker News) reject them so the feed reaches [RssSkraper].
 */
internal fun String.isFeedUrl(): Boolean {
    val path = runCatching { URL(this).path }.getOrNull()?.lowercase() ?: return false
    return FEED_SUFFIXES.any { path.endsWith(it) } || "/rss/" in path
}
