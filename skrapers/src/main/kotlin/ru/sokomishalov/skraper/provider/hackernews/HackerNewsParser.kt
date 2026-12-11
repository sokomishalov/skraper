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
package ru.sokomishalov.skraper.provider.hackernews

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getLong
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.net.URLDecoder
import java.time.Instant

/**
 * Pure parsing of Algolia HN Search hits, the Firebase user record and Hacker News urls.
 */
internal object HackerNewsParser {

    const val WEB_URL: String = "https://news.ycombinator.com"

    /** Algolia endpoint (`search` or `search_by_date`) and its `tags` filter. */
    data class ListQuery(val endpoint: String, val tags: String)

    /** Maps a Hacker News list url (full url or path with query) to an Algolia query; null when it is not a list. */
    fun parseListQuery(url: String): ListQuery? {
        return when (pathOf(url).trim('/').substringBefore('/')) {
            "", "news", "front" -> ListQuery("search", "front_page")
            "newest" -> ListQuery("search_by_date", "story")
            "ask" -> ListQuery("search_by_date", "ask_hn")
            "show" -> ListQuery("search_by_date", "show_hn")
            "submitted" -> parseUserId(url)?.let { ListQuery("search_by_date", "story,author_$it") }
            else -> null
        }
    }

    /** Value of the `id` query parameter (user name). */
    fun parseUserId(url: String): String? {
        return queryOf(url)
            .split('&')
            .firstOrNull { it.startsWith("id=") }
            ?.substringAfter('=')
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf { it.isNotBlank() }
    }

    fun parsePosts(json: String): List<Post> {
        return json.readJsonNodes()?.get("hits")?.mapNotNull { parsePost(it) }.orEmpty()
    }

    fun parseTotalPages(json: String): Int? = json.readJsonNodes()?.getInt("nbPages")

    /** Page info of a Firebase `/user/<id>.json` response (`null` body for unknown users). */
    fun parsePageInfo(json: String): PageInfo? {
        val root = json.readJsonNodes()?.takeIf { it.isObject } ?: return null
        val id = root.text("id") ?: return null
        return PageInfo(
            nick = id,
            name = id,
            description = root.text("about")?.htmlToText()?.takeIf { it.isNotBlank() },
            url = userUrl(id)
        )
    }

    private fun parsePost(hit: JsonNode): Post? {
        val id = hit.text("objectID") ?: return null
        val title = hit.text("title") ?: hit.text("comment_text")?.htmlToText()
        val body = hit.text("story_text")?.htmlToText() ?: hit.text("url")
        val author = hit.text("author")
        return Post(
            id = id,
            text = listOfNotNull(title, body).joinToString("\n"),
            publishedAt = hit.getLong("created_at_i")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = hit.getInt("points"),
                comments = hit.getInt("num_comments"),
            ),
            url = "$WEB_URL/item?id=$id",
            author = author?.let { Author(nick = it, name = it, url = userUrl(it)) }
        )
    }

    private fun userUrl(id: String): String = "$WEB_URL/user?id=$id"

    private fun pathOf(url: String): String = url.substringBefore('?').let { runCatching { URI(it).path }.getOrNull() ?: it }.orEmpty()

    private fun queryOf(url: String): String = url.substringAfter('?', "")

    private fun JsonNode.text(path: String): String? {
        return getString(path)?.takeIf { it.isNotBlank() && it != "null" }
    }
}
