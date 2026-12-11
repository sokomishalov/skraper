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
package ru.sokomishalov.skraper.internal.parse

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.UnknownMedia
import ru.sokomishalov.skraper.model.Video
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

internal data class FeedItem(
    val id: String,
    val title: String?,
    val link: String?,
    val publishedAt: Instant?,
    val author: String?,
    val html: String?,
    val enclosures: List<Media>
)

internal data class Feed(
    val title: String?,
    val description: String?,
    val link: String?,
    val image: String?,
    val items: List<FeedItem>
)

/**
 * Parses RSS 2.0 and Atom documents. Never throws on malformed dates; they become null.
 */
internal fun parseFeed(xml: String): Feed {
    val doc = Jsoup.parse(xml, "", Parser.xmlParser())
    val itemEls = doc.select("item, entry")
    val itemSet = itemEls.toSet()

    // Channel-level elements are those not nested inside an item/entry.
    fun channel(selector: String): Element? = doc.select(selector).firstOrNull { el ->
        el.parents().none { it in itemSet }
    }

    val link = doc.select("channel > link, feed > link").filter { it !in itemSet }.let { links ->
        links.firstOrNull { it.hasAttr("href") && (it.attr("rel").isBlank() || it.attr("rel") == "alternate") }
            ?.attr("href")
            ?: links.firstOrNull { !it.hasAttr("href") }?.text()?.ifBlank { null }
    }

    return Feed(
        title = channel("channel > title, feed > title")?.text()?.ifBlank { null },
        description = channel("channel > description, feed > subtitle")?.text()?.ifBlank { null },
        link = link,
        image = channel("channel > image > url, feed > logo, feed > icon")?.text()?.ifBlank { null },
        items = itemEls.map { it.toFeedItem() }
    )
}

/**
 * Strips tags, turning block boundaries and `<br>` into newlines.
 */
internal fun String.htmlToText(): String {
    val body = Jsoup.parse(this).body()
    val sb = StringBuilder()
    fun walk(node: Node) {
        when {
            node is TextNode -> sb.append(node.wholeText)
            node is Element && node.tagName() == "br" -> sb.append('\n')
            node is Element -> {
                val block = node.isBlock
                if (block && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                node.childNodes().forEach(::walk)
                if (block && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
            }
        }
    }
    body.childNodes().forEach(::walk)
    return sb.toString().lines().joinToString("\n") { it.trim() }.trim()
}

private fun Element.toFeedItem(): FeedItem {
    val link = itemLink()
    val title = selectFirst("title")?.text()?.ifBlank { null }
    val id = firstOf("guid", "id")?.text()?.ifBlank { null } ?: link ?: title.orEmpty()
    val published = firstOf("pubDate", "published", "updated", "dc|date")?.text()?.parseFeedDate()
    val author = firstOf("dc|creator", "author > name", "author")?.text()?.ifBlank { null }
    // Atom type="html" content is entity-escaped text and CDATA is kept as text, so wholeText() yields the HTML.
    val html: String? = firstOf("content|encoded", "content", "description", "summary")?.wholeText()?.ifBlank { null }
    return FeedItem(id, title, link, published, author, html, enclosures())
}

/** First match by selector priority (a comma selector would return document order instead). */
private fun Element.firstOf(vararg selectors: String): Element? = selectors.firstNotNullOfOrNull { selectFirst(it) }

private fun Element.itemLink(): String? {
    val links = select("link")
    return links.firstOrNull { it.hasAttr("href") && it.attr("rel") == "alternate" }?.attr("href")
        ?: links.firstOrNull { it.hasAttr("href") && it.attr("rel").isBlank() }?.attr("href")
        ?: links.firstOrNull { !it.hasAttr("href") }?.text()?.ifBlank { null }
}

private fun Element.enclosures(): List<Media> {
    val result = mutableListOf<Media>()
    select("enclosure, link[rel=enclosure]").forEach { el ->
        val url = el.attr("url").ifBlank { el.attr("href") }
        if (url.isNotBlank()) result += mediaOf(url, el.attr("type"))
    }
    select("media|thumbnail").forEach { el ->
        el.attr("url").takeIf { it.isNotBlank() }?.let { result += Image(it) }
    }
    select("media|content").forEach { el ->
        val url = el.attr("url")
        if (url.isNotBlank()) {
            val type = el.attr("type").ifBlank { el.attr("medium") }
            result += mediaOf(url, type)
        }
    }
    return result.distinctBy { it.url }
}

private fun mediaOf(url: String, type: String): Media = when {
    type.startsWith("image") -> Image(url)
    type.startsWith("video") -> Video(url)
    type.startsWith("audio") -> Audio(url)
    else -> UnknownMedia(url)
}

private val RFC_1123_LENIENT: DateTimeFormatter = DateTimeFormatterBuilder()
    .parseCaseInsensitive()
    .appendPattern("[EEE, ]d MMM yyyy HH:mm[:ss]")
    .optionalStart().appendLiteral(' ').optionalStart().appendZoneOrOffsetId().optionalEnd().optionalEnd()
    .optionalStart().appendLiteral(' ').optionalStart().appendPattern("xx").optionalEnd().optionalEnd()
    .toFormatter(Locale.ENGLISH)

private fun String.parseFeedDate(): Instant? {
    val s = trim()
    if (s.isEmpty()) return null
    runCatching { return Instant.parse(s) }
    runCatching { return OffsetDateTime.parse(s).toInstant() }
    runCatching { return ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }
    runCatching {
        val parsed = RFC_1123_LENIENT.parse(s)
        return runCatching { ZonedDateTime.from(parsed).toInstant() }
            .getOrElse { java.time.LocalDateTime.from(parsed).toInstant(ZoneOffset.UTC) }
    }
    return null
}
