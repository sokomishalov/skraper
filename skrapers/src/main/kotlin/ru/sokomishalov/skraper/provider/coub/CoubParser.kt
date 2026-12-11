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
package ru.sokomishalov.skraper.provider.coub

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByClass
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByTag
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Instant

/**
 * Pure mapping of Coub channel timeline JSON (`/api/v2/timeline/channel/<name>`) and channel pages to skraper models.
 */
internal object CoubParser {

    private const val BASE_URL = CoubSkraper.BASE_URL

    fun parsePosts(timeline: JsonNode?): List<Post> {
        return timeline?.get("coubs")?.toList().orEmpty().map { it.toPost() }
    }

    fun parsePageInfo(document: Document?): PageInfo? {
        if (document == null) return null
        val og = document.openGraph()

        return PageInfo(
            nick = og["url"]?.removeSuffix("/")?.substringAfterLast("/"),
            name = og["title"],
            description = og["description"]?.split(".")?.lastOrNull()?.removePrefix(" ")?.takeIf { it.isNotBlank() },
            avatar = og["image"]?.toImage(),
            statistics = PageStatistics(
                followers = document.getFirstElementByClass("follows-counter")?.getFirstElementByTag("span")?.text()?.parseCompactCount()?.toInt(),
            )
        )
    }

    private fun JsonNode.toPost(): Post {
        val permalink = getString("permalink")?.takeIf { it.isNotBlank() }
        val channel = getString("channel.permalink")?.takeIf { it.isNotBlank() }
        return Post(
            id = getString("id").orEmpty(),
            text = getString("title"),
            publishedAt = getString("published_at")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            statistics = PostStatistics(
                views = getInt("views_count"),
                likes = getInt("likes_count"),
                comments = getInt("comments_count"),
                reposts = getInt("recoubs_count"),
            ),
            media = listOf(
                Video(
                    url = getByPath("file_versions.html5.video")?.getFirstByPath("higher", "high", "med", "low")?.getString("url").orEmpty(),
                    aspectRatio = get("size").toList().let { it.getOrNull(0)?.asInt() / it.getOrNull(1)?.asInt() },
                    duration = getLong("duration")?.let { Duration.ofSeconds(it) },
                    thumbnail = getString("picture")?.toImage()
                )
            ),
            url = permalink?.let { "$BASE_URL/view/$it" },
            author = channel?.let {
                Author(
                    nick = it,
                    name = getString("channel.title") ?: it,
                    url = "$BASE_URL/$it",
                    avatar = getString("channel.avatar_versions.template")?.replace("%{version}", "medium")?.toImage()
                )
            }
        )
    }
}
