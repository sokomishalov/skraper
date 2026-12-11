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
package ru.sokomishalov.skraper.provider.tiktok

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.parse.scriptJson
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Instant

/**
 * Pure mapping of the tiktok.com creator embed page (`__FRONTITY_CONNECT_STATE__`) to skraper models.
 */
internal object TikTokParser {

    private const val BASE_URL = TikTokSkraper.WEB_URL

    /**
     * Latest videos of the creator (the embed page has no pagination), newest first as the page lists them.
     */
    fun parsePosts(document: Document?, username: String): List<Post> {
        val page = pageState(document, username) ?: return emptyList()
        return page.get("videoList")?.toList().orEmpty().mapNotNull { it.toPost(username) }
    }

    fun parsePageInfo(document: Document?, username: String): PageInfo? {
        val user = pageState(document, username)?.get("userInfo")?.takeIf { it.hasNonNull("uniqueId") } ?: return null
        val nick = user.getString("uniqueId")
        return PageInfo(
            nick = nick,
            name = user.getString("nickname") ?: nick,
            description = user.getString("signature"),
            statistics = PageStatistics(
                followers = user.getInt("followerCount"),
                following = user.getInt("followingCount"),
            ),
            avatar = user.getString("avatarThumbUrl")?.toImage(),
            url = "$BASE_URL/@$nick"
        )
    }

    private fun pageState(document: Document?, username: String): JsonNode? {
        return document
            ?.scriptJson("__FRONTITY_CONNECT_STATE__")
            ?.readJsonNodes()
            ?.getByPath("source.data")
            ?.get("/embed/@$username")
    }

    private fun JsonNode.toPost(fallbackUser: String): Post? {
        val id = getString("id")?.takeIf { it.isNotBlank() } ?: return null
        val user = getString("authorUniqueId") ?: fallbackUser
        val aspectRatio = getDouble("width") / getDouble("height")
        val postUrl = "$BASE_URL/@$user/video/$id"
        return Post(
            id = id,
            text = getString("desc"),
            // TikTok video ids are snowflakes: the top bits are the unix creation time in seconds
            publishedAt = id.toLongOrNull()?.let { Instant.ofEpochSecond(it ushr 32) },
            statistics = PostStatistics(views = getInt("playCount")),
            media = listOf(
                Video(
                    // some embed items carry no playAddr: fall back to the page url, which Skraper.resolve can open
                    url = getString("playAddr")?.takeIf { it.isNotBlank() } ?: postUrl,
                    aspectRatio = aspectRatio,
                    thumbnail = getString("coverUrl")?.let { Image(url = it, aspectRatio = aspectRatio) }
                )
            ),
            url = postUrl,
            author = Author(nick = user, url = "$BASE_URL/@$user")
        )
    }
}
