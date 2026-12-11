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

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseFeed
import ru.sokomishalov.skraper.internal.parse.scriptJson
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post

/**
 * Pure parsing of Pinterest RSS feeds and profile pages.
 */
internal object PinterestParser {

    private const val PROFILE_URL = "https://www.pinterest.com"

    /** Parses `/<user>/feed.rss/` or `/<user>/<board>.rss`. */
    fun parsePosts(xml: String, username: String? = null): List<Post> {
        val feed = parseFeed(xml)
        val author = username?.let { Author(nick = it, name = feed.title ?: it, url = "$PROFILE_URL/$it/") }
        return feed.items.map { item ->
            val images = item.html
                ?.let { Jsoup.parseBodyFragment(it).select("img[src]") }
                ?.map { Image(url = it.attr("src")) }
                .orEmpty()
            Post(
                id = (item.link ?: item.id).trimEnd('/').substringAfterLast('/'),
                text = item.title,
                publishedAt = item.publishedAt,
                media = (item.enclosures + images).distinctBy { it.url },
                url = item.link,
                author = author
            )
        }
    }

    /** Profile og tags, enriched with the `users` entry of `__PWS_INITIAL_PROPS__` when present. */
    fun parsePageInfo(document: Document?, username: String? = null): PageInfo? {
        document ?: return null
        val og = document.openGraph()
        val user = findUser(document, username)

        if (user == null) {
            val title = og["title"] ?: return null
            val nick = title.substringAfterLast(" (", "").substringBefore(")").ifBlank { username }
            return PageInfo(
                nick = nick,
                name = title.substringBefore(" (").ifBlank { null },
                description = og["description"]?.substringAfter(" | ", ""),
                avatar = og["image"]?.let { Image(it) },
                url = og["url"]
            )
        }

        val nick = user.getString("username")
        return PageInfo(
            nick = nick,
            name = user.getString("full_name"),
            description = user.getString("about") ?: og["description"]?.substringAfter(" | ", ""),
            statistics = PageStatistics(
                posts = user.getInt("pin_count"),
                followers = user.getInt("follower_count"),
                following = user.getInt("following_count"),
            ),
            avatar = (user.getString("image_xlarge_url") ?: og["image"])?.let { Image(it) },
            url = og["url"] ?: nick?.let { "$PROFILE_URL/$it/" }
        )
    }

    private fun findUser(document: Document, username: String?) = document
        .scriptJson("__PWS_INITIAL_PROPS__")
        ?.let { runCatching { it.readJsonNodes() }.getOrNull() }
        ?.get("initialReduxState")?.get("users")
        ?.elements()?.asSequence()
        ?.filter { it.has("username") }
        ?.let { users -> users.firstOrNull { username == null || it.getString("username").equals(username, true) } }
}
