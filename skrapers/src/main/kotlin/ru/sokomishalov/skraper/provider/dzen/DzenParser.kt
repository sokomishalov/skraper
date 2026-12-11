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

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.net.URLEncoder
import java.time.Instant

/**
 * Pure parsing of the Dzen `launcher/export` channel feed.
 */
internal object DzenParser {

    const val WEB_URL: String = "https://dzen.ru"

    private const val EXPORT_URL: String = "$WEB_URL/api/v3/launcher/export"

    /** `/<slug>` or `/id/<id>` (also as a full dzen url) to the export api url. */
    fun exportUrl(channel: String): String {
        val path = (if ("://" in channel) runCatching { URI(channel).path }.getOrNull() else channel.substringBefore('?')).orEmpty().trim('/')
        return if (path.startsWith("id/")) {
            "$EXPORT_URL?channel_id=${path.removePrefix("id/").enc()}"
        } else {
            "$EXPORT_URL?channel_name=${path.enc()}"
        }
    }

    /** Only `card` items are posts: the feed is interleaved with shorts/video floors and other blocks. */
    fun parsePosts(json: String): List<Post> {
        val channel = json.readJsonNodes()?.get("items")?.toList().orEmpty()
        return channel.filter { it.text("type") == "card" }.mapNotNull { parseCard(it) }
    }

    /** Ready url of the next page. */
    fun parseNextLink(json: String): String? = json.readJsonNodes()?.get("more")?.text("link")

    fun parseChannelInfo(json: String): PageInfo? {
        val source = json.readJsonNodes()?.get("channel")?.get("source")?.takeIf { it.isObject } ?: return null
        val shareLink = source.text("feed_share_link")
        val nick = source.text("url") ?: shareLink?.trimEnd('/')?.substringAfter("://")?.substringAfter('/')?.takeIf { it.isNotBlank() }
        val name = source.text("title") ?: nick ?: return null
        return PageInfo(
            nick = nick,
            name = name,
            description = source.text("description"),
            statistics = PageStatistics(followers = source.get("subscribers")?.asText()?.parseCompactCount()?.toInt()),
            avatar = source.text("logo")?.let { Image(it) },
            cover = source.get("cover")?.text("urlTemplate")?.replace("{size}", "orig")?.let { Image(it) },
            url = shareLink
        )
    }

    private fun parseCard(card: JsonNode): Post? {
        val id = card.text("id") ?: return null
        val domain = card.text("domain_title")
        return Post(
            id = id,
            text = listOfNotNull(card.text("title"), card.text("text")).joinToString("\n"),
            publishedAt = card.text("publication_date")?.toLongOrNull()?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                comments = card.get("socialInfo")?.text("commentCount")?.toIntOrNull(),
                views = card.text("views")?.parseCompactCount()?.toInt(),
            ),
            // video can not be resolved without a session: the cover is the media of every card
            media = listOfNotNull(card.text("image")?.let { Image(it) }),
            url = card.text("share_link") ?: card.text("link")?.substringBefore('?'),
            author = domain?.let { Author(nick = it, name = it) }
        )
    }

    private fun String.enc(): String = URLEncoder.encode(this, "UTF-8")

    private fun JsonNode.text(path: String): String? {
        return getString(path)?.takeIf { it.isNotBlank() && it != "null" }
    }
}
