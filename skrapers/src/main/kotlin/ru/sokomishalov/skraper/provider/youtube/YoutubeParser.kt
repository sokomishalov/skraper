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
package ru.sokomishalov.skraper.provider.youtube

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Duration.ZERO
import java.time.Instant
import java.time.Period
import java.time.chrono.ChronoPeriod
import java.time.temporal.ChronoUnit.DAYS
import java.time.temporal.TemporalAmount

/**
 * Pure mapping of a YouTube channel/search page (embedded `ytInitialData`) to skraper models.
 */
internal object YoutubeParser {

    private const val BASE_URL = YoutubeSkraper.BASE_URL

    private val VIDEO_ID_REGEX = Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/embed/|/live/)([A-Za-z0-9_-]{6,})""")

    /**
     * Extracts the video id from `watch?v=`, `youtu.be/`, `/shorts/`, `/embed/` and `/live/` urls.
     */
    fun parseVideoId(url: String): String? = VIDEO_ID_REGEX.find(url)?.groupValues?.get(1)

    /**
     * Picks the highest-resolution muxed mp4 (with a plain `url`) from an InnerTube `player` response.
     */
    fun parsePlayerVideo(player: JsonNode?): Video? {
        val format = player
            ?.get("streamingData")
            ?.get("formats")
            ?.toList()
            .orEmpty()
            .filter { it.getString("mimeType")?.startsWith("video/mp4") == true && !it.getString("url").isNullOrBlank() }
            .maxByOrNull { (it.getInt("width") ?: 0) * (it.getInt("height") ?: 0) }
            ?: return null

        return Video(
            url = format.getString("url").orEmpty(),
            aspectRatio = format.getInt("width") / format.getInt("height"),
            duration = format.getString("approxDurationMs")?.toLongOrNull()?.let { Duration.ofMillis(it) }
        )
    }

    /**
     * @param now reference instant for relative "N days ago" timestamps
     */
    fun parsePosts(page: Document?, now: Instant = Instant.now()): List<Post> {
        val jsonMetadata = page?.readJsonMetadata()
        return listOf(
            "videoRenderer",
            "gridVideoRenderer"
        ).flatMap { field ->
            jsonMetadata?.findParents(field)?.map { it[field] }.orEmpty()
        }.map { it.toPost(now) }
    }

    fun parsePageInfo(page: Document?): PageInfo? {
        val jsonMetadata = page?.readJsonMetadata()

        return jsonMetadata?.run {
            PageInfo(
                nick = getString("metadata.channelMetadataRenderer.vanityChannelUrl")?.substringAfter("/user/"),
                name = getString("metadata.channelMetadataRenderer.title"),
                description = getString("metadata.channelMetadataRenderer.description"),
                statistics = PageStatistics(
                    followers = (getString("header.c4TabbedHeaderRenderer.subscriberCountText.simpleText")
                        ?: getString("header.pageHeaderRenderer.content.pageHeaderViewModel.metadata.contentMetadataViewModel.metadataRows.1.metadataParts.0.text.content"))
                        ?.extractAmount(),
                ),
                avatar = (getByPath("header.c4TabbedHeaderRenderer.avatar.thumbnails")
                    ?: getByPath("metadata.channelMetadataRenderer.avatar.thumbnails")).extractImage(),
                cover = (getByPath("header.c4TabbedHeaderRenderer.banner.thumbnails")
                    ?: getByPath("header.pageHeaderRenderer.content.pageHeaderViewModel.banner.imageBannerViewModel.image.sources")).extractImage()
            )
        }
    }

    private fun Document.readJsonMetadata(): JsonNode? {
        return this
            .getElementsByTag("script")
            .mapNotNull { it.html() }
            .find { "ytInitialData" in it }
            ?.substringAfter("var ytInitialData = ")
            .readJsonNodes()
    }

    private fun JsonNode.toPost(now: Instant): Post {
        val videos = extractVideos()
        val authorName = getString("ownerText.runs.0.text")
        val authorPath = getString("ownerText.runs.0.navigationEndpoint.browseEndpoint.canonicalBaseUrl")
        return Post(
            id = getString("videoId").orEmpty(),
            text = getString("title.runs.0.text"),
            publishedAt = getString("publishedTimeText")?.extractTimeAgo(now),
            statistics = PostStatistics(
                views = getString("viewCountText.simpleText")?.substringBefore(" ")?.replace(",", "")?.toIntOrNull(),
            ),
            media = videos,
            url = videos.firstOrNull()?.url,
            author = authorName?.let { Author(name = it, url = authorPath?.let { p -> BASE_URL + p }) }
        )
    }

    private fun JsonNode.extractVideos(): List<Video> {
        return listOf(Video(
            url = BASE_URL + getString("navigationEndpoint.commandMetadata.webCommandMetadata.url"),
            duration = getString("thumbnailOverlays.0.thumbnailOverlayTimeStatusRenderer.text.simpleText")?.extractDuration(),
            thumbnail = getByPath("thumbnail.thumbnails")?.lastOrNull()?.run {
                Image(
                    url = getString("url").orEmpty(),
                    aspectRatio = getInt("width") / getInt("height")
                )
            }
        ))
    }

    private fun JsonNode?.extractImage(): Image? {
        return this
            ?.toList()
            ?.takeLast(3)
            ?.map { node ->
                val url = node.getString("url")?.let { if (it.startsWith("//")) "https:${it}" else it }.orEmpty()
                val ratio = node.getInt("width") / node.getInt("height")

                Image(url = url, aspectRatio = ratio)
            }
            ?.firstOrNull()
    }

    private fun String.extractTimeAgo(now: Instant): Instant? {
        val amount = split(" ")
            .firstOrNull()
            ?.toIntOrNull()
            ?: 1

        val temporalAmount: TemporalAmount = when {
            contains("moment", ignoreCase = true) -> Duration.ofMillis(amount.toLong())
            contains("second", ignoreCase = true) -> Duration.ofSeconds(amount.toLong())
            contains("minute", ignoreCase = true) -> Duration.ofMinutes(amount.toLong())
            contains("hour", ignoreCase = true) -> Duration.ofHours(amount.toLong())
            contains("day", ignoreCase = true) -> Duration.ofDays(amount.toLong())
            contains("week", ignoreCase = true) -> Period.ofWeeks(amount)
            contains("month", ignoreCase = true) -> Period.ofMonths(amount)
            contains("year", ignoreCase = true) -> Period.ofYears(amount)
            else -> ZERO
        }
        val millisAgo = when (temporalAmount) {
            is Duration -> temporalAmount.toMillis()
            is ChronoPeriod -> Duration.ofDays(temporalAmount.get(DAYS)).toMillis()
            else -> 0
        }

        return Instant.ofEpochMilli(now.toEpochMilli() - millisAgo)
    }

    private fun String.extractDuration(): Duration {
        return this
            .trim()
            .split(":")
            .map { it.toLongOrNull() }
            .run {
                val hms = size == 3
                val hours = if (hms) getOrNull(0) ?: 0L else 0
                val minutes = getOrNull(if (hms) 1 else 0) ?: 0L
                val seconds = getOrNull(if (hms) 2 else 1) ?: 0L

                Duration.ofSeconds(seconds) + Duration.ofMinutes(minutes) + Duration.ofHours(hours)
            }
    }

    private fun String.extractAmount(): Int? {
        return substringBefore(" ").parseCompactCount()?.toInt()
    }
}
