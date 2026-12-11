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

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.Jsoup
import ru.sokomishalov.skraper.internal.parse.jsonLd
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime

internal object LinkedinParser {

    const val WEB_URL: String = "https://www.linkedin.com"

    private val POST_TYPES = setOf("SocialMediaPosting", "DiscussionForumPosting", "Article")
    private val ACTIVITY_ID = Regex("""activity-(\d+)""")
    private val FOLLOWERS = Regex("""([\d,.\s]+[kKmM]?)\+?\s+followers""")

    /** @property path `company/<slug>` or `in/<user>` */
    data class Target(val path: String) {
        val url: String get() = "$WEB_URL/$path"
        val nick: String get() = path.substringAfter('/')
    }

    /** Maps a LinkedIn company (`/company/<slug>`) or profile (`/in/<user>`) url or path to a [Target]. */
    fun parseTarget(url: String): Target? {
        val path = url.substringBefore('?').let { runCatching { URI(it).path }.getOrNull() ?: return null }.orEmpty()
        val segments = path.split('/').filter { it.isNotBlank() }
        val kind = segments.getOrNull(0)?.takeIf { it == "company" || it == "in" } ?: return null
        val name = segments.getOrNull(1) ?: return null
        return Target("$kind/$name")
    }

    /**
     * Posts and articles of a public page from the JSON-LD `@graph`, in page order.
     * An auth wall (HTTP 999 or login page) carries no JSON-LD and yields an empty list.
     */
    fun parsePosts(html: String): List<Post> {
        return Jsoup.parse(html).jsonLd().filter { it.getString("@type") in POST_TYPES }.mapNotNull(::parsePost).distinctBy { it.id }
    }

    /** Company (`Organization`) or profile (`Person`) page info, or null when the page carries no such entity. */
    fun parsePageInfo(html: String): PageInfo? {
        val doc = Jsoup.parse(html)
        val og = doc.openGraph()
        val entity = doc.jsonLd().firstOrNull { it.getString("@type") == "Organization" || it.getString("@type") == "Person" } ?: return null
        val url = (entity.getString("url") ?: og["url"])?.trimEnd('/')
        val name = entity.getString("name")?.trim() ?: return null
        val followers = entity.get("interactionStatistic").counters().firstOrNull { it.getString("interactionType")?.endsWith("FollowAction") == true }
            ?.get("userInteractionCount")?.takeIf { it.isNumber }?.asLong()
            ?: og["description"]?.let { FOLLOWERS.find(it)?.groupValues?.get(1)?.parseCompactCount() }
        val description = entity.getString("description")?.takeIf { it.isNotBlank() }
            ?: og["description"]?.substringAfter("on LinkedIn. ", "")?.takeIf { it.isNotBlank() }
        val image = entity.get("logo")?.getString("contentUrl") ?: entity.get("image")?.getString("contentUrl") ?: og["image"]
        return PageInfo(
            nick = url?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: name,
            name = name,
            description = description,
            statistics = followers?.let { PageStatistics(followers = it.toInt()) },
            avatar = image?.let { Image(url = it) },
            url = url,
        )
    }

    private fun parsePost(node: JsonNode): Post? {
        val url = node.getString("url") ?: node.getString("mainEntityOfPage")?.takeIf { it.startsWith("http") } ?: return null
        val id = ACTIVITY_ID.find(node.getString("mainEntityOfPage").orEmpty())?.groupValues?.get(1)
            ?: ACTIVITY_ID.find(url)?.groupValues?.get(1)
            ?: url.substringBefore('?').trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
            ?: return null
        val author = node.get("author")?.takeIf { it.isObject }?.let { a ->
            val authorUrl = a.getString("url")?.trimEnd('/')
            val name = a.getString("name")
            (authorUrl?.substringAfterLast('/') ?: name)?.let { nick -> Author(nick = nick, name = name ?: nick, url = authorUrl) }
        }
        val likes = node.get("interactionStatistic").counters().firstOrNull { it.getString("interactionType")?.endsWith("LikeAction") != false }
            ?.get("userInteractionCount")?.takeIf { it.isNumber }?.asInt()
        return Post(
            id = id,
            text = node.getString("text")?.takeIf { it.isNotBlank() } ?: node.getString("headline").orEmpty(),
            publishedAt = node.getString("datePublished")?.let(::parseInstant),
            statistics = PostStatistics(likes = likes),
            media = listOfNotNull(node.get("image")?.getString("url")?.let { Image(url = it) }),
            url = url,
            author = author,
        )
    }

    private fun JsonNode?.counters(): List<JsonNode> = when {
        this == null || isNull -> emptyList()
        isArray -> toList()
        else -> listOf(this)
    }

    private fun parseInstant(value: String): Instant? = runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
}
