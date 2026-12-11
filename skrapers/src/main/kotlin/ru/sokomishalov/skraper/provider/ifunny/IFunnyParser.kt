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
package ru.sokomishalov.skraper.provider.ifunny

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.parse.extractJsonAfter
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Instant

/**
 * Pure mapping of iFunny pages (`window.__INITIAL_STATE__` payload) to skraper models.
 */
internal object IFunnyParser {

    private const val STATE_PREFIX = "window.__INITIAL_STATE__="

    fun parsePosts(document: Document?): List<Post> {
        return extractPageJson(document)?.getByPath("feed.items")?.toList().orEmpty().map { it.toPost() }
    }

    fun parsePageInfo(document: Document?): PageInfo? {
        return extractPageJson(document)?.getByPath("user.data")?.run {
            PageInfo(
                nick = getString("nick"),
                description = getString("about"),
                statistics = PageStatistics(
                    followers = getInt("subscribers"),
                    following = getInt("subscriptions"),
                ),
                avatar = getFirstByPath("avatar.l", "avatar.m", "avatar.s", "avatar.url")?.asText()?.toImage(),
                cover = getString("coverUrl")?.toImage()
            )
        }
    }

    private fun extractPageJson(document: Document?): JsonNode? {
        return document
            ?.getElementsByTag("script")
            ?.find { STATE_PREFIX in it.html() }
            ?.html()
            ?.extractJsonAfter(STATE_PREFIX)
            ?.readJsonNodes()
    }

    private fun JsonNode.toPost(): Post {
        val url = getString("url").orEmpty()
        val aspectRatio = getDouble("size.w") / getDouble("size.h")
        val nick = getString("creator.nick")?.takeIf { it.isNotBlank() }
        return Post(
            id = getString("id").orEmpty(),
            text = getString("title"),
            publishedAt = getLong("published")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = getInt("smiles"),
                comments = getInt("comments"),
            ),
            media = listOf(
                when (getString("type")) {
                    "picture" -> Image(
                        url = url,
                        aspectRatio = aspectRatio
                    )
                    else -> Video(
                        url = url,
                        aspectRatio = aspectRatio
                    )
                }
            ),
            url = getString("link")?.takeIf { it.isNotBlank() },
            author = nick?.let {
                Author(
                    nick = it,
                    url = "${IFunnySkraper.BASE_URL}/user/$it",
                    avatar = getFirstByPath("creator.avatar.l", "creator.avatar.m", "creator.avatar.s", "creator.avatar.url")?.asText()?.toImage()
                )
            }
        )
    }
}
