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

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.extractJsonAfter
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.time.OffsetDateTime

internal object HabrParser {

    const val WEB_URL: String = "https://habr.com"

    private const val PINIA_PREFIX = "window.__PINIA_STATE__="

    enum class Kind { HUB, USER }

    data class Target(val kind: Kind, val name: String)

    /** Maps a hub (`/ru/hubs/<hub>/...`) or user (`/ru/users/<login>/...`) url or path to a [Target]. */
    fun parseTarget(url: String): Target? {
        val path = url.substringBefore('?').let { runCatching { URI(it).path }.getOrNull() ?: it }.orEmpty()
        val segments = path.split('/').filter { it.isNotBlank() }
        val idx = segments.indexOfFirst { it == "hubs" || it == "users" }
        if (idx < 0) return null
        val name = segments.getOrNull(idx + 1)?.takeIf { it.isNotBlank() } ?: return null
        return Target(if (segments[idx] == "hubs") Kind.HUB else Kind.USER, name)
    }

    /** Articles of a list page, in the page order. */
    fun parsePosts(html: String): List<Post> {
        val list = articlesList(html) ?: return emptyList()
        val byId = list.get("articlesList")?.takeIf { it.isObject } ?: return emptyList()
        val ordered = list.get("articlesIds")?.takeIf { it.isObject }?.elements()?.asSequence()?.firstOrNull()
            ?.mapNotNull { it.asText() }
            ?.mapNotNull { byId.get(it) }
        return (ordered ?: byId.elements().asSequence().toList()).mapNotNull { parsePost(it) }
    }

    /** `pagesCount` is a map of list key to page count (`{"ARTICLES_LIST_BY_HUB_ALL_KOTLIN_": 106}`). */
    fun parsePagesCount(html: String): Int? {
        val count = articlesList(html)?.get("pagesCount") ?: return null
        return (if (count.isObject) count.elements().asSequence().firstOrNull() else count)?.takeIf { it.isInt }?.asInt()
    }

    /** `/kek/v2/users/<login>/card` response. */
    fun parseUserInfo(json: String): PageInfo? {
        val root = json.readJsonNodes()?.takeIf { it.isObject } ?: return null
        val login = root.text("alias") ?: return null
        return PageInfo(
            nick = login,
            name = root.text("fullname") ?: login,
            description = root.text("speciality"),
            statistics = PageStatistics(
                posts = root.getInt("counterStats.postCount"),
                followers = root.getInt("followStats.followersCount"),
                following = root.getInt("followStats.followCount"),
            ),
            avatar = root.text("avatarUrl")?.let { Image(url = absolute(it)) },
            url = "$WEB_URL/ru/users/$login/",
        )
    }

    /** `/kek/v2/hubs/<hub>/profile` response. */
    fun parseHubInfo(json: String): PageInfo? {
        val root = json.readJsonNodes()?.takeIf { it.isObject } ?: return null
        val alias = root.text("alias") ?: return null
        return PageInfo(
            nick = alias,
            name = root.text("titleHtml")?.htmlToText() ?: alias,
            description = (root.text("fullDescriptionHtml") ?: root.text("descriptionHtml"))?.htmlToText()?.takeIf { it.isNotBlank() },
            statistics = PageStatistics(
                posts = root.getInt("statistics.postsCount"),
                followers = root.getInt("statistics.subscribersCount"),
            ),
            avatar = root.text("imageUrl")?.let { Image(url = absolute(it)) },
            url = "$WEB_URL/ru/hubs/$alias/",
        )
    }

    private fun articlesList(html: String): JsonNode? {
        return html.extractJsonAfter(PINIA_PREFIX)?.readJsonNodes()?.get("articlesList")?.takeIf { it.isObject }
    }

    private fun parsePost(node: JsonNode): Post? {
        val id = node.text("id") ?: return null
        val title = node.text("titleHtml")?.htmlToText()
        val lead = node.get("leadData")?.text("textHtml")?.htmlToText()
        val stats = node.get("statistics")
        val author = node.get("author")?.let { a ->
            a.text("alias")?.let { Author(nick = it, name = a.text("fullname") ?: it, url = "$WEB_URL/ru/users/$it/", avatar = a.text("avatarUrl")?.let { u -> Image(url = absolute(u)) }) }
        }
        return Post(
            id = id,
            text = listOfNotNull(title, lead?.takeIf { it.isNotBlank() }).joinToString("\n"),
            publishedAt = node.text("timePublished")?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() },
            statistics = PostStatistics(
                likes = stats?.getInt("score"),
                comments = stats?.getInt("commentsCount"),
                views = stats?.get("readingCount")?.count()?.toInt(),
            ),
            media = listOfNotNull(node.get("leadData")?.text("imageUrl")?.let { Image(url = absolute(it)) }),
            url = "$WEB_URL/ru/articles/$id/",
            author = author,
        )
    }

    /** Habr serializes counters both as numbers and as compact strings (`"28K"`). */
    private fun JsonNode.count(): Long? = if (isNumber) asLong() else asText().parseCompactCount()

    private fun absolute(url: String): String = if (url.startsWith("//")) "https:$url" else url

    private fun JsonNode.text(path: String): String? = getString(path)?.takeIf { it.isNotBlank() && it != "null" }
}
