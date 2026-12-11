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
package ru.sokomishalov.skraper.provider.vimeo

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseFeed
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getLong
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.Video
import java.time.Duration

/**
 * Pure parsing of Vimeo RSS feeds, profile pages and player configs.
 */
internal object VimeoParser {

    private const val BASE_URL = "https://vimeo.com"

    /** Parses `/channels/<c>/videos/rss` or `/<user>/videos/rss`. */
    fun parsePosts(xml: String, username: String? = null): List<Post> {
        val feed = parseFeed(xml)
        // Per-item `media:content` data FeedItem does not expose: duration and credited author.
        val extras = Jsoup.parse(xml, "", Parser.xmlParser()).select("item").map { item ->
            val content = item.selectFirst("media|content")
            Pair(
                content?.attr("duration")?.toLongOrNull()?.let { Duration.ofSeconds(it) },
                content?.selectFirst("media|credit")?.text()?.ifBlank { null }
            )
        }
        val aligned = extras.size == feed.items.size
        return feed.items.mapIndexed { index, item ->
            val (duration, credit) = if (aligned) extras[index] else Pair(null, null)
            val id = item.link?.substringBefore('?')?.trimEnd('/')?.substringAfterLast('/')
                ?: item.id.substringAfterLast("clip")
            val author = when {
                username != null -> Author(nick = username, name = credit ?: username, url = "$BASE_URL/$username")
                credit != null -> Author(nick = credit, name = credit)
                else -> null
            }
            Post(
                id = id,
                text = listOfNotNull(item.title, item.html?.htmlToText()?.ifBlank { null }).joinToString("\n").ifBlank { null },
                publishedAt = item.publishedAt,
                media = listOf(Video(
                    url = "$BASE_URL/$id",
                    thumbnail = item.enclosures.filterIsInstance<Image>().firstOrNull(),
                    duration = duration
                )),
                url = item.link,
                author = author
            )
        }
    }

    /** User or channel page og tags. */
    fun parsePageInfo(document: Document?): PageInfo? {
        document ?: return null
        val og = document.openGraph()
        val url = og["url"]
        val name = og["title"] ?: return null
        return PageInfo(
            nick = url?.trimEnd('/')?.substringAfterLast('/'),
            name = name,
            description = og["description"].orEmpty(),
            avatar = og["image"]?.let { Image(it) },
            url = url
        )
    }

    /**
     * Applies `player.vimeo.com/video/<id>/config` to [media]: the highest-resolution progressive file,
     * else the HLS playlist. Returns [media] unchanged when the config has neither.
     */
    fun resolveVideo(media: Video, config: JsonNode): Video {
        val files = config.path("request").path("files")
        val progressive = files.path("progressive").toList().filter { !it.getString("url").isNullOrBlank() }
        val best = progressive.maxByOrNull { it.getInt("height") ?: 0 }?.getString("url")
        val hls = files.path("hls").path("cdns").let { cdns ->
            val default = files.path("hls").getString("default_cdn")
            // DRM-protected playlists (cbcs, skd:// keys) cannot be downloaded: skip them.
            listOfNotNull(cdns.get(default)).plus(cdns.elements().asSequence())
                .mapNotNull { it.getString("url") }
                .firstOrNull { it.isNotBlank() && "/playlist/drm/" !in it && "skd://" !in it }
        }
        val url = best ?: hls ?: return media

        val video = config.path("video")
        val width = video.getInt("width")
        val height = video.getInt("height")
        return media.copy(
            url = url,
            thumbnail = media.thumbnail ?: video.getString("thumbnail_url")?.let { Image(it) },
            duration = media.duration ?: video.getLong("duration")?.let { Duration.ofSeconds(it) },
            aspectRatio = media.aspectRatio ?: if (width != null && height != null && height > 0) width.toDouble() / height else null
        )
    }
}
