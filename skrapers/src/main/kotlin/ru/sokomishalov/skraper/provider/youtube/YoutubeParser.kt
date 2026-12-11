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
import java.time.Instant

/**
 * Pure mapping of a YouTube channel/search page (embedded `ytInitialData`) to skraper models.
 */
internal object YoutubeParser {

    private const val BASE_URL = YoutubeSkraper.BASE_URL

    private val TIME_AGO_REGEX = Regex("""(\d+)\s*([A-Za-z]+)""")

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
     * Reads `videoRenderer`/`gridVideoRenderer` (search, legacy) and `lockupViewModel` (channel videos tab) entries.
     *
     * @param now reference instant for relative "N days ago" timestamps
     */
    fun parsePosts(page: Document?, now: Instant = Instant.now()): List<Post> {
        val jsonMetadata = page?.readJsonMetadata() ?: return emptyList()
        val channel = jsonMetadata.toChannelAuthor()

        val renderers = listOf(
            "videoRenderer",
            "gridVideoRenderer"
        ).flatMap { field ->
            jsonMetadata.findParents(field).map { it[field] }
        }.map { it.toPost(now) }

        val lockups = jsonMetadata
            .findParents("lockupViewModel")
            .map { it["lockupViewModel"] }
            .filter { it.getString("contentType") == "LOCKUP_CONTENT_TYPE_VIDEO" }
            .map { it.toLockupPost(now, channel) }

        return renderers + lockups
    }

    fun parsePageInfo(page: Document?): PageInfo? {
        val jsonMetadata = page?.readJsonMetadata()

        return jsonMetadata?.run {
            PageInfo(
                nick = getString("metadata.channelMetadataRenderer.vanityChannelUrl")?.substringAfterLast("/")?.removePrefix("@"),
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

    /** `MrBeast` of `/@MrBeast` or `http://www.youtube.com/@MrBeast`; null for `/channel/<id>` urls. */
    private fun String.handle(): String? {
        return substringAfterLast("/").takeIf { it.startsWith("@") }?.removePrefix("@")?.takeIf { it.isNotBlank() }
    }

    private fun JsonNode.toChannelAuthor(): Author? {
        val name = getString("metadata.channelMetadataRenderer.title") ?: return null
        return Author(
            nick = getString("metadata.channelMetadataRenderer.vanityChannelUrl")?.handle(),
            name = name,
            url = getString("metadata.channelMetadataRenderer.channelUrl")
        )
    }

    private fun JsonNode.toLockupPost(now: Instant, channel: Author?): Post {
        val id = getString("contentId").orEmpty()
        val url = "$BASE_URL/watch?v=$id"
        val parts = getByPath("metadata.lockupMetadataViewModel.metadata.contentMetadataViewModel.metadataRows")
            ?.flatMap { row -> row["metadataParts"]?.toList().orEmpty() }
            ?.mapNotNull { it.getString("text.content") }
            .orEmpty()
        val views = parts.firstOrNull { "ago" !in it }?.substringBefore(" ")?.parseCompactCount()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
        val published = parts.firstOrNull { it.endsWith("ago") }?.extractTimeAgo(now)

        val duration = getByPath("contentImage.thumbnailViewModel.overlays")
            ?.flatMap { it.get("thumbnailBottomOverlayViewModel")?.get("badges")?.toList().orEmpty() }
            ?.firstNotNullOfOrNull { it.getString("thumbnailBadgeViewModel.text") }
            ?.takeIf { it.firstOrNull()?.isDigit() == true }
            ?.extractDuration()

        val thumbnail = getByPath("contentImage.thumbnailViewModel.image.sources")?.lastOrNull()?.run {
            Image(url = getString("url").orEmpty(), aspectRatio = getInt("width") / getInt("height"))
        }

        return Post(
            id = id,
            text = getString("metadata.lockupMetadataViewModel.title.content"),
            publishedAt = published,
            statistics = PostStatistics(views = views),
            media = listOf(Video(url = url, duration = duration, thumbnail = thumbnail)),
            url = url,
            author = channel
        )
    }

    private fun JsonNode.toPost(now: Instant): Post {
        val videos = extractVideos()
        val authorName = getString("ownerText.runs.0.text")
        val authorPath = getString("ownerText.runs.0.navigationEndpoint.browseEndpoint.canonicalBaseUrl")
        return Post(
            id = getString("videoId").orEmpty(),
            text = getString("title.runs.0.text"),
            publishedAt = (getString("publishedTimeText.simpleText") ?: getString("publishedTimeText"))?.extractTimeAgo(now),
            statistics = PostStatistics(
                views = getString("viewCountText.simpleText")?.substringBefore(" ")?.replace(",", "")?.toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt(),
            ),
            media = videos,
            url = videos.firstOrNull()?.url,
            author = authorName?.let { Author(nick = authorPath?.handle(), name = it, url = authorPath?.let { p -> BASE_URL + p }) }
        )
    }

    private fun JsonNode.extractVideos(): List<Video> {
        return listOf(Video(
            url = "$BASE_URL/watch?v=${getString("videoId").orEmpty()}",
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

    /**
     * Understands both "3 days ago" and the abbreviated "12d ago" / "5mo ago" / "17y ago" forms.
     */
    private fun String.extractTimeAgo(now: Instant): Instant? {
        val match = TIME_AGO_REGEX.find(this)
        val amount = match?.groupValues?.get(1)?.toLongOrNull() ?: 1L
        val unit = match?.groupValues?.get(2)?.lowercase().orEmpty()

        val duration = when {
            unit.startsWith("mo") && !unit.startsWith("mom") -> Duration.ofDays(amount * 30)
            unit.startsWith("mom") || contains("moment", ignoreCase = true) -> Duration.ZERO
            unit.startsWith("s") -> Duration.ofSeconds(amount)
            unit.startsWith("m") -> Duration.ofMinutes(amount)
            unit.startsWith("h") -> Duration.ofHours(amount)
            unit.startsWith("d") -> Duration.ofDays(amount)
            unit.startsWith("w") -> Duration.ofDays(amount * 7)
            unit.startsWith("y") -> Duration.ofDays(amount * 365)
            else -> return null
        }
        return now.minus(duration)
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
