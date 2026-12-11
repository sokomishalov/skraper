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
package ru.sokomishalov.skraper.provider.instagram

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Instant

/**
 * Pure mapping of Instagram web_profile_info / logged_out_web_info JSON to skraper models.
 */
internal object InstagramParser {

    fun parsePosts(nodes: JsonNode?, isTag: Boolean): List<Post> {
        val postNodes = when {
            isTag -> nodes?.getByPath("data.hashtag.edge_hashtag_to_media.edges")
            else -> nodes?.getByPath("data.user.edge_owner_to_timeline_media.edges")
        }

        return postNodes
            ?.map { it["node"] }
            .orEmpty()
            .map { it.toPost() }
    }

    fun parsePageInfo(nodes: JsonNode?, isTag: Boolean): PageInfo? {
        val infoNodes = when {
            isTag -> nodes?.getByPath("data.hashtag")
            else -> nodes?.getByPath("data.user")
        }

        return infoNodes?.run {
            PageInfo(
                nick = getFirstByPath("username", "name")?.asText(),
                name = getString("full_name"),
                statistics = PageStatistics(
                    posts = getFirstByPath("edge_hashtag_to_media.count", "edge_owner_to_timeline_media.count")?.asInt(),
                    followers = getInt("edge_followed_by.count"),
                    following = getInt("edge_follow.count"),
                ),
                description = getString("biography"),
                avatar = getFirstByPath("profile_pic_url_hd", "profile_pic_url")?.asText()?.toImage(),
            )
        }
    }

    private val PROFILE_COUNTS_REGEX = Regex("""([\d.,]+[KMBkmb]?)\s+Followers,\s+([\d.,]+[KMBkmb]?)\s+Following,\s+([\d.,]+[KMBkmb]?)\s+Posts""")
    private val PROFILE_TITLE_REGEX = Regex("""^(.*?)\s*\(@([^)]+)\)""")

    /**
     * Page info from the og tags of a profile page; Instagram serves them to crawler user agents even though the same page
     * is an empty login-walled shell for browsers.
     */
    fun parseProfilePage(document: Document?): PageInfo? {
        if (document == null) return null
        val og = document.openGraph()
        val title = PROFILE_TITLE_REGEX.find(og["title"].orEmpty())
        val nick = title?.groupValues?.get(2) ?: og["url"]?.trimEnd('/')?.substringAfterLast("/") ?: return null
        val counts = PROFILE_COUNTS_REGEX.find(og["description"].orEmpty())?.groupValues

        return PageInfo(
            nick = nick,
            name = title?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: nick,
            statistics = PageStatistics(
                followers = counts?.get(1)?.parseCompactCount()?.toInt(),
                following = counts?.get(2)?.parseCompactCount()?.toInt(),
                posts = counts?.get(3)?.parseCompactCount()?.toInt(),
            ),
            avatar = og["image"]?.toImage(),
        )
    }

    private fun JsonNode.toPost(): Post {
        val shortcode = getString("shortcode")
        val ownerName = getString("owner.username")
        return Post(
            id = getString("id").orEmpty(),
            text = getString("edge_media_to_caption.edges.0.node.text").orEmpty(),
            publishedAt = getLong("taken_at_timestamp")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = getInt("edge_media_preview_like.count"),
                views = getInt("video_view_count"),
                comments = getInt("edge_media_to_comment.count"),
            ),
            media = extractPostMediaItems(),
            url = shortcode?.let { "${InstagramSkraper.BASE_URL}/p/$it" },
            author = ownerName?.let { Author(nick = it, url = "${InstagramSkraper.BASE_URL}/$it") }
        )
    }

    private fun JsonNode.extractPostMediaItems(): List<Media> {
        val isVideo = this["is_video"].asBoolean()
        val aspectRatio = this["dimensions"]?.run { getDouble("width") / getDouble("height") }
        val shortcodeUrl = "${InstagramSkraper.BASE_URL}/p/${getString("shortcode")}"

        return listOf(
            when {
                isVideo -> Video(
                    url = getString("video_url") ?: shortcodeUrl,
                    aspectRatio = aspectRatio,
                    thumbnail = get("thumbnail_resources")?.lastOrNull()?.let {
                        Image(
                            url = it.getString("src").orEmpty(),
                            aspectRatio = it.getDouble("config_width") / it.getDouble("config_height")
                        )
                    }
                )
                else -> Image(
                    url = getString("display_url") ?: shortcodeUrl,
                    aspectRatio = aspectRatio
                )
            }
        )
    }
}
