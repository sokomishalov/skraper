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

import ru.sokomishalov.skraper.internal.parse.Feed
import ru.sokomishalov.skraper.internal.parse.FeedItem
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.parse.parseFeed
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import java.net.URL

/**
 * Pure mapping of RSS 2.0 / Atom documents to [Post] and [PageInfo].
 */
internal object RssParser {

    fun parsePosts(xml: String): List<Post> = parseFeed(xml).items.map { it.toPost() }

    fun parsePageInfo(xml: String, feedUrl: String): PageInfo? {
        val feed = parseFeed(xml)
        if (feed.title == null && feed.items.isEmpty()) return null
        return feed.toPageInfo(feedUrl)
    }

    private fun Feed.toPageInfo(feedUrl: String): PageInfo {
        val nick = (link ?: feedUrl).hostOrNull()?.removePrefix("www.") ?: title
        return PageInfo(
            nick = nick,
            name = title ?: nick,
            description = description,
            avatar = image?.let { Image(it) },
            url = link ?: feedUrl
        )
    }

    private fun FeedItem.toPost(): Post {
        val body = html?.htmlToText().orEmpty()
        val text = listOf(title.orEmpty(), body).filter { it.isNotBlank() }.joinToString("\n\n")
        return Post(
            id = id,
            text = text,
            publishedAt = publishedAt,
            media = enclosures,
            url = link,
            author = author?.let { Author(name = it) }
        )
    }

    private fun String.hostOrNull(): String? = runCatching { URL(this).host }.getOrNull()?.ifBlank { null }
}
