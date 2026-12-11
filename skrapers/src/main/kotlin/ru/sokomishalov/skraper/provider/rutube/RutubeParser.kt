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
package ru.sokomishalov.skraper.provider.rutube

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import ru.sokomishalov.skraper.model.Video
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * Pure parsing of the Rutube public JSON API (channel videos, channel profile, play options).
 */
internal object RutubeParser {

    const val WEB_URL: String = "https://rutube.ru"

    // timestamps carry no offset; Rutube serves Moscow time
    private val MOSCOW: ZoneOffset = ZoneOffset.ofHours(3)
    private val VIDEO_ID_REGEX = Regex("""/(?:video|play/embed|embed)/([0-9a-f]{32})""")

    fun parsePosts(json: String): List<Post> {
        val root = json.readJsonNodes() ?: return emptyList()
        return root["results"]?.mapNotNull { parsePost(it) }.orEmpty()
    }

    /** Next page url, only while `has_next` is true. */
    fun parseNextPage(json: String): String? {
        val root = json.readJsonNodes() ?: return null
        if (root["has_next"]?.asBoolean() != true) return null
        return root.text("next")
    }

    fun parsePageInfo(json: String): PageInfo? {
        val root = json.readJsonNodes() ?: return null
        val id = root.text("id") ?: return null
        return PageInfo(
            nick = id,
            name = root.text("name") ?: id,
            description = root.text("description"),
            statistics = PageStatistics(
                posts = root.getInt("video_count"),
                followers = root.getInt("subscribers_count"),
            ),
            avatar = (root.text("avatar_url") ?: root.text("appearance.avatar_image"))?.let { Image(it) },
            cover = (root.text("appearance.cover_image") ?: root.text("appearance.image"))?.let { Image(it) },
            url = channelUrl(id)
        )
    }

    /** The HLS playlist of a `play/options` response. */
    fun parseStreamUrl(json: String): String? {
        val root = json.readJsonNodes() ?: return null
        return root.text("video_balancer.m3u8") ?: root.text("video_balancer.default")
    }

    fun parseVideoId(url: String): String? = VIDEO_ID_REGEX.find(url)?.groupValues?.get(1)

    fun channelUrl(id: String): String = "$WEB_URL/channel/$id/"

    private fun parsePost(video: JsonNode): Post? {
        val id = video.text("id") ?: return null
        val title = video.text("title").orEmpty()
        val description = video.text("description")
        val url = video.text("video_url") ?: "$WEB_URL/video/$id/"
        val authorId = video.text("author.id")
        return Post(
            id = id,
            text = listOfNotNull(title.takeIf { it.isNotBlank() }, description).joinToString("\n\n"),
            publishedAt = (video.text("publication_ts") ?: video.text("created_ts"))?.let(::parseTimestamp),
            statistics = PostStatistics(views = video.getInt("hits")),
            media = listOf(
                Video(
                    url = url,
                    thumbnail = video.text("thumbnail_url")?.let { Image(it) },
                    duration = video.getInt("duration")?.takeIf { it > 0 }?.let { Duration.ofSeconds(it.toLong()) }
                )
            ),
            url = url,
            author = authorId?.let {
                Author(
                    nick = it,
                    name = video.text("author.name") ?: it,
                    url = channelUrl(it),
                    avatar = video.text("author.avatar_url")?.let { a -> Image(a) }
                )
            }
        )
    }

    private fun parseTimestamp(value: String): Instant? {
        return runCatching { LocalDateTime.parse(value).toInstant(MOSCOW) }.getOrNull()
    }

    /** Text value of [path], null when absent or JSON null. */
    private fun JsonNode.text(path: String): String? {
        return getByPath(path)?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }
    }
}
