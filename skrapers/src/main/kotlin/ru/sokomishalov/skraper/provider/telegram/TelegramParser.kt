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
@file:Suppress("DuplicatedCode")

package ru.sokomishalov.skraper.provider.telegram

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import ru.sokomishalov.skraper.internal.jsoup.*
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Pure mapping of t.me/s/ channel pages and t.me channel info pages to skraper models.
 */
internal object TelegramParser {

    private const val BASE_URL = TelegramSkraper.BASE_URL

    /**
     * Posts of the page that are older than or equal to [cursorId], newest first.
     * The last (oldest) node is not part of the result unless [includeCursor]: it is the next page cursor, see [parseNextCursor].
     */
    fun parsePosts(document: Document?, cursorId: Long? = null, includeCursor: Boolean = false): List<Post> {
        return messageNodes(document, cursorId)
            .let { if (includeCursor) it else it.dropLast(1) }
            .map { it.toPost() }
    }

    /**
     * Post id (e.g. `/durov/123`) the next page request starts from, null when the page has no posts.
     */
    fun parseNextCursor(document: Document?, cursorId: Long? = null): String? {
        return messageNodes(document, cursorId).lastOrNull()?.extractId()
    }

    fun parsePageInfo(document: Document?): PageInfo? {
        return document?.run {
            PageInfo(
                nick = title().substringAfterLast("@"),
                name = getFirstElementByClass("tgme_page_title")?.getFirstElementByTag("span")?.wholeText(),
                description = getFirstElementByClass("tgme_page_description")?.wholeText(),
                statistics = PageStatistics(
                    followers = getFirstElementByClass("tgme_page_extra")?.ownText()?.substringBeforeLast(" members")?.replace(" ", "")?.toIntOrNull(),
                ),
                avatar = getFirstElementByClass("tgme_page_photo_image")?.attr("src")?.toImage()
            )
        }
    }

    private fun messageNodes(document: Document?, cursorId: Long?): List<Element> {
        return document
            ?.getFirstElementByTag("main")
            ?.getElementsByClass("tgme_widget_message")
            ?.toList()
            ?.filter {
                val id = it.extractId().substringAfterLast("/").toLongOrNull()
                if (id != null && cursorId != null) cursorId >= id else true
            }
            ?.reversed()
            .orEmpty()
    }

    private fun Element.toPost(): Post {
        val id = extractId()
        val channel = id.removePrefix("/").substringBefore("/").takeIf { it.isNotEmpty() }
        return Post(
            id = id,
            text = extractText(),
            statistics = PostStatistics(
                views = extractViewsCount(),
            ),
            publishedAt = extractPublishedAt(),
            media = extractMedia(),
            url = BASE_URL + id,
            author = channel?.let {
                Author(
                    nick = it,
                    name = getFirstElementByClass("tgme_widget_message_owner_name")?.wholeText()?.trim()?.takeIf { n -> n.isNotEmpty() } ?: it,
                    url = "$BASE_URL/$it"
                )
            }
        )
    }

    private fun Element.extractId(): String {
        return "/" + attr("data-post").orEmpty()
    }

    private fun Element.extractText(): String {
        return getFirstElementByClass("tgme_widget_message_text")
            ?.wholeText()
            .orEmpty()
    }

    private fun Element.extractViewsCount(): Int? {
        return getFirstElementByClass("tgme_widget_message_views")
            ?.ownText()
            ?.parseCompactCount()
            ?.toInt()
    }

    private fun String.extractDuration(): Duration {
        return this
            .trim()
            .split(":")
            .map { it.toLongOrNull() }
            .run {
                val hours = getOrNull(0) ?: 0L
                val minutes = getOrNull(1) ?: 0L
                val seconds = getOrNull(2) ?: 0L

                Duration.ofSeconds(seconds) + Duration.ofMinutes(minutes) + Duration.ofHours(hours)
            }
    }

    private fun Element.extractPublishedAt(): Instant? {
        return getFirstElementByAttribute("datetime")
            ?.attr("datetime")
            ?.let { ZonedDateTime.parse(it).toInstant() }
    }

    private fun Element.extractMedia(): List<Media> {
        val videoNode = getFirstElementByClass("tgme_widget_message_video_player")
        val videoUrlNode = videoNode?.getFirstElementByTag("video")
        val imageNode = getFirstElementByClass("tgme_widget_message_photo_wrap")
        return when {
            videoUrlNode != null -> {
                val aspectRatio = videoNode.attr("data-ratio")
                    .toDoubleOrNull()
                    ?: getFirstElementByClass("tgme_widget_message_video_wrap")
                        ?.calculatePaddingTopAspectRatio()

                listOf(Video(
                    url = videoUrlNode.attr("src").orEmpty(),
                    aspectRatio = aspectRatio,
                    duration = getFirstElementByClass("message_video_duration")?.ownText()?.extractDuration(),
                    thumbnail = videoNode.getFirstElementByClass("tgme_widget_message_video_thumb")?.let {
                        Image(
                            url = it.getBackgroundImageUrl(),
                            aspectRatio = aspectRatio
                        )
                    }
                ))
            }
            imageNode != null -> {
                listOf(
                    Image(
                        url = imageNode.getBackgroundImageUrl(),
                        aspectRatio = getFirstElementByClass("tgme_widget_message_photo")?.calculatePaddingTopAspectRatio()
                    )
                )
            }
            else -> {
                emptyList()
            }
        }
    }

    private fun Element.calculatePaddingTopAspectRatio(): Double? {
        return getStyle("padding-top")
            ?.removeSuffix("%")
            ?.toDoubleOrNull()
            ?.let { 100 / it }
    }
}
