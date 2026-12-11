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
package ru.sokomishalov.skraper.provider.vk

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.extractJsonAfter
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Instant

/**
 * One page of a VK wall: [posts] plus the cursor ([nextFrom]) for the next `wall.get` call.
 */
internal data class VkWallPage(
    val posts: List<Post>,
    val nextFrom: String?,
    val ownerId: String?,
)

/**
 * Pure mapping of the `apiPrefetchCache` blob embedded in vk.com pages and of `wall.get` API responses to skraper models.
 */
internal object VkParser {

    private const val BASE_URL = VkSkraper.BASE_URL
    private const val PREFETCH_MARKER = "\"apiPrefetchCache\":"

    /**
     * First wall page from the community HTML; null when the page has no `wall.get` prefetch (personal pages, closed walls).
     */
    fun parseWallPage(html: String): VkWallPage? {
        val call = prefetch(html).firstOrNull { it.text("method") == "wall.get" && it.has("response") } ?: return null
        val ownerId = call.text("request.domain")?.takeIf { it.toLongOrNull() != null }
        return parseWallResponse(call.get("response"), ownerId)
    }

    /**
     * Maps a `wall.get` `response` object (same shape in the prefetch and in the API reply).
     */
    fun parseWallResponse(response: JsonNode, ownerId: String? = null): VkWallPage {
        val items = response.get("items")?.toList().orEmpty()
        val owners = (response.get("groups")?.toList().orEmpty() + response.get("profiles")?.toList().orEmpty())
            .mapNotNull { owner -> owner.get("id")?.asLong()?.let { it to owner } }
            .toMap()

        return VkWallPage(
            posts = items.mapNotNull { it.toPost(owners) },
            nextFrom = response.text("next_from"),
            ownerId = ownerId ?: items.firstOrNull()?.text("owner_id"),
        )
    }

    /**
     * Community info from the (merged) `groups.getById` prefetch entries, or a personal profile from `users.get`.
     */
    fun parsePageInfo(html: String): PageInfo? {
        val calls = prefetch(html)

        val group = calls
            .filter { it.text("method") == "groups.getById" }
            .mapNotNull { it.get("response")?.get("groups")?.firstOrNull() }
            .takeIf { it.isNotEmpty() }
        if (group != null) return group.toCommunityInfo()

        val user = calls
            .filter { it.text("method") == "users.get" }
            .mapNotNull { it.get("response")?.firstOrNull() }
            .firstOrNull { it.text("first_name") != null || it.text("first_name_nom") != null }
        return user?.toUserInfo()
    }

    private fun prefetch(html: String): List<JsonNode> {
        return html
            .extractJsonAfter(PREFETCH_MARKER)
            ?.let { runCatching { it.readJsonNodes() }.getOrNull() }
            ?.toList()
            .orEmpty()
    }

    private fun List<JsonNode>.toCommunityInfo(): PageInfo {
        fun field(name: String): String? = firstNotNullOfOrNull { it.text(name) }
        return PageInfo(
            nick = field("screen_name"),
            name = field("name"),
            description = field("description"),
            statistics = PageStatistics(followers = firstNotNullOfOrNull { it.getInt("members_count") }),
            avatar = field("photo_200")?.toImage() ?: field("photo_100")?.toImage(),
            cover = firstNotNullOfOrNull { it.get("cover")?.get("images")?.maxByOrNull { image -> image.getInt("width") ?: 0 } }
                ?.let { Image(url = it.text("url").orEmpty(), aspectRatio = it.aspectRatio()) },
        )
    }

    private fun JsonNode.toUserInfo(): PageInfo {
        return PageInfo(
            nick = text("domain") ?: text("screen_name") ?: text("id")?.let { "id$it" },
            name = listOfNotNull(text("first_name") ?: text("first_name_nom"), text("last_name")).joinToString(" "),
            description = text("status"),
            statistics = PageStatistics(followers = getInt("followers_count") ?: getInt("counters.followers")),
            avatar = (text("photo_max") ?: text("photo_400") ?: text("photo_200"))?.toImage(),
        )
    }

    private fun JsonNode.toPost(owners: Map<Long, JsonNode>): Post? {
        val id = getLong("id")?.takeIf { it != 0L } ?: return null
        val ownerId = text("owner_id") ?: return null
        val wallId = "wall${ownerId}_$id"

        return Post(
            id = wallId,
            text = text("text"),
            publishedAt = getLong("date")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = getInt("likes.count"),
                reposts = getInt("reposts.count"),
                comments = getInt("comments.count"),
                views = getInt("views.count"),
            ),
            media = get("attachments")?.toList().orEmpty().mapNotNull { it.toMedia() },
            url = "$BASE_URL/$wallId",
            author = (get("from_id")?.asLong() ?: ownerId.toLongOrNull())?.let { owners[Math.abs(it)] }?.toAuthor(),
        )
    }

    private fun JsonNode.toMedia(): Media? {
        return when (text("type")) {
            "photo" -> get("photo")?.get("sizes")?.largest()?.let { Image(url = it.text("url").orEmpty(), aspectRatio = it.aspectRatio()) }
            "video" -> get("video")?.let { video ->
                val owner = video.text("owner_id")
                val id = video.text("id")
                if (owner == null || id == null) return null
                Video(
                    url = "$BASE_URL/video${owner}_$id",
                    aspectRatio = video.aspectRatio(),
                    thumbnail = video.get("image")?.largest()?.let { Image(url = it.text("url").orEmpty(), aspectRatio = it.aspectRatio()) },
                    duration = video.getLong("duration")?.let { Duration.ofSeconds(it) },
                )
            }
            else -> null
        }
    }

    private fun JsonNode.toAuthor(): Author? {
        val nick = text("screen_name")
        return Author(
            nick = nick,
            name = text("name") ?: listOfNotNull(text("first_name"), text("last_name")).joinToString(" ").ifBlank { nick },
            url = nick?.let { "$BASE_URL/$it" },
            avatar = (text("photo_100") ?: text("photo_200"))?.toImage(),
        )
    }

    private fun JsonNode.largest(): JsonNode? = toList().filter { it.has("url") }.maxByOrNull { (it.getInt("width") ?: 0) * (it.getInt("height") ?: 0) }

    private fun JsonNode.aspectRatio(): Double? {
        val width = getInt("width")?.takeIf { it > 0 }
        val height = getInt("height")?.takeIf { it > 0 }
        return if (width != null && height != null) width.toDouble() / height else null
    }

    private fun JsonNode.text(path: String): String? {
        return getByPath(path)?.takeIf { !it.isNull && !it.isMissingNode }?.asText()?.takeIf { it.isNotEmpty() }
    }
}
