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
package ru.sokomishalov.skraper.provider.odnoklassniki

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByAttributeValue
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByClass
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getLong
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.*
import java.time.Duration

/**
 * Pure mapping of ok.ru group pages to skraper models.
 */
internal object OdnoklassnikiParser {

    private const val BASE_URL = OdnoklassnikiSkraper.BASE_URL

    fun parsePosts(document: Document?): List<Post> {
        return document
            ?.getElementsByAttribute("data-feed-id")
            ?.toList()
            .orEmpty()
            .map { it.toPost() }
    }

    fun parsePageInfo(document: Document?): PageInfo? {
        if (document == null) return null
        val og = document.openGraph()

        return PageInfo(
            nick = og["url"]?.substringAfterLast("/"),
            name = og["title"].orEmpty().substringBefore(" |"),
            description = og["description"].orEmpty(),
            avatar = og["image"]?.toImage(),
        )
    }

    private fun Element.toPost(): Post {
        val groupLink = getFirstElementByClass("group-link")?.attr("href")?.takeIf { it.startsWith("/") }
        val nick = groupLink?.removePrefix("/")?.substringBefore("/")?.takeIf { it.isNotEmpty() }
        val topicHref = select("a[href*=/topic/]").firstOrNull()?.attr("href")

        return Post(
            id = attr("data-feed-id").orEmpty(),
            text = getFirstElementByClass("media-text_cnt")?.wholeText(),
            statistics = PostStatistics(
                likes = widgetCount("like"),
                comments = widgetCount("comment"),
                reposts = widgetCount("reshare"),
            ),
            media = getElementsByClass("vid-card").mapNotNull { it.getFirstElementByClass("vid-card_cnt_w")?.id()?.substringAfterLast("_")?.takeWhile { it.isDigit() }?.let { "${BASE_URL}/video/${it}" }?.toVideo() }
                    + getElementsByAttribute("data-mp4src").mapNotNull { it.attr("data-mp4src").absoluteUrl()?.toVideo() }
                    + getElementsByClass("collage_img").mapNotNull { it.attr("src").absoluteUrl()?.toImage() },
            url = topicHref?.takeIf { it.startsWith("/") }?.let { BASE_URL + it.substringBefore("?") },
            author = nick?.let {
                Author(
                    nick = it,
                    name = getFirstElementByClass("feed_h_heading")?.wholeText()?.trim()?.takeIf { n -> n.isNotEmpty() } ?: it,
                    url = "$BASE_URL$groupLink",
                    avatar = getFirstElementByClass("feed-avatar-img")?.attr("src")?.takeIf { s -> s.isNotBlank() }?.toImage()
                )
            }
        )
    }

    /**
     * ok.ru serves protocol-relative (`//host/...`) as well as absolute (`https://host/...`) urls.
     */
    private fun String.absoluteUrl(): String? {
        return when {
            isBlank() -> null
            startsWith("//") -> "https:$this"
            startsWith("/") -> BASE_URL + this
            else -> this
        }
    }

    /**
     * The best mp4 of a video page's `OKVideo` player block (`data-options.flashvars.metadata.videos`), applied to [media].
     */
    fun parseVideo(document: Document?, media: Video): Video? {
        val metadata = document
            ?.getElementsByAttribute("data-options")
            ?.firstNotNullOfOrNull { element ->
                element.attr("data-options").readJsonNodes()?.get("flashvars")?.get("metadata")
            }
            ?.let { if (it.isTextual) it.asText().readJsonNodes() else it }
            ?: return null

        val renditions = metadata.get("videos")?.toList().orEmpty().filter { !it.getString("url").isNullOrBlank() }
        val best = QUALITY_ORDER.firstNotNullOfOrNull { name -> renditions.firstOrNull { it.getString("name") == name } }
            ?: renditions.lastOrNull()
            ?: return null

        return media.copy(
            url = best.getString("url").orEmpty().absoluteUrl().orEmpty(),
            aspectRatio = metadata.getInt("movie.width") / metadata.getInt("movie.height"),
            duration = metadata.getLong("movie.duration")?.let { Duration.ofSeconds(it) } ?: media.duration,
            thumbnail = metadata.getString("movie.poster")?.absoluteUrl()?.toImage() ?: media.thumbnail
        )
    }

    private val QUALITY_ORDER = listOf("full", "quad", "ultra", "hd", "sd", "low", "lowest", "mobile")

    private fun Element.widgetCount(type: String): Int? {
        return getFirstElementByAttributeValue("data-widget-item-type", type)
            ?.getFirstElementByClass("widget_count")
            ?.let { counter -> counter.html().parseCompactCount()?.toInt() ?: 0.takeIf { counter.hasClass("__empty") } }
    }
}
