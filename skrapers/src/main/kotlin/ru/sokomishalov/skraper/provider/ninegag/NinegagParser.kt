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
package ru.sokomishalov.skraper.provider.ninegag

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.number.minus
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.internal.string.unescapeJson
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Instant

/**
 * Pure mapping of 9GAG pages (`window._config = JSON.parse("...")` payload) to skraper models.
 */
internal object NinegagParser {

    fun parsePosts(document: Document?): List<Post> {
        return extractJsonData(document)?.getByPath("data.posts")?.toList().orEmpty().map { it.toPost() }
    }

    /**
     * Query string (cursor) of the next page, e.g. `after=aXXXX&c=10`; empty string when there is none.
     */
    fun parseNextCursor(document: Document?): String {
        return extractJsonData(document)?.getString("data.nextCursor").orEmpty()
    }

    fun parsePageInfo(document: Document?): PageInfo? {
        return extractJsonData(document)?.getByPath("data.posts.0.postSection")?.run {
            PageInfo(
                nick = getString("url")?.substringAfterLast("/"),
                name = getString("name"),
                avatar = getString("imageUrl")?.toImage()
            )
        }
    }

    /**
     * First video of a single post page (`data.post`), null when the page has no video.
     */
    fun parseVideo(document: Document?): Media? {
        return extractJsonData(document)
            ?.getByPath("data.post")
            ?.extractPostMediaItems()
            ?.find { it is Video }
    }

    private fun extractJsonData(document: Document?): JsonNode? {
        return document
            ?.getElementsByTag("script")
            ?.firstOrNull { it.html().startsWith("window._config") }
            ?.html()
            ?.removePrefix("window._config = JSON.parse(\"")
            ?.removeSuffix("\");")
            ?.unescapeJson()
            ?.readJsonNodes()
    }

    private fun JsonNode.toPost(): Post {
        return Post(
            id = getString("id").orEmpty(),
            text = getString("title"),
            publishedAt = getLong("creationTs")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = getInt("upVoteCount") - getInt("downVoteCount"),
                comments = getInt("commentsCount"),
            ),
            media = extractPostMediaItems(),
            url = getString("url")?.takeIf { it.isNotBlank() }
        )
    }

    private fun JsonNode.extractPostMediaItems(): List<Media> {
        return when {
            getInt("images.image460sv.duration") != null -> listOf(Video(
                url = getString("images.image460sv.url").orEmpty(),
                aspectRatio = getByPath("images.image460sv")?.run {
                    getDouble("width") / getDouble("height")
                },
                duration = getLong("images.image460sv.duration")?.run {
                    Duration.ofSeconds(this)
                }
            ))
            else -> listOf(Image(
                url = getString("images.image460.url").orEmpty(),
                aspectRatio = getByPath("images.image460")?.run {
                    getDouble("width") / getDouble("height")
                }
            ))
        }
    }
}
