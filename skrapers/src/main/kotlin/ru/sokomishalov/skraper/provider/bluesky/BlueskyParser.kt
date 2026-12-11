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
package ru.sokomishalov.skraper.provider.bluesky

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

/**
 * Pure parsing of the Bluesky AppView JSON (getAuthorFeed, searchPosts, getProfile).
 */
internal object BlueskyParser {

    const val WEB_URL: String = "https://bsky.app"

    /**
     * Posts of a `getAuthorFeed` (`feed[].post`) or `searchPosts` (`posts[]`) response.
     * Feed items that are reposts (`reason` is `app.bsky.feed.defs#reasonRepost`) are skipped:
     * only the account's own posts are returned. Replies are not filtered here: [BlueskySkraper] asks the author feed
     * to exclude them (`posts_no_replies`), hashtag search results may contain them.
     */
    fun parsePosts(json: String): List<Post> {
        val root = json.readJsonNodes() ?: return emptyList()
        val posts = root["feed"]
            ?.filterNot { it.getString("reason.\$type") == "app.bsky.feed.defs#reasonRepost" }
            ?.mapNotNull { it["post"] }
            ?: root["posts"]?.toList().orEmpty()
        return posts.mapNotNull { parsePost(it) }
    }

    fun parseCursor(json: String): String? {
        return json.readJsonNodes()?.getString("cursor")?.takeIf { it.isNotBlank() }
    }

    fun parsePageInfo(json: String): PageInfo? {
        val root = json.readJsonNodes() ?: return null
        val handle = root.text("handle") ?: return null
        return PageInfo(
            nick = handle,
            name = root.text("displayName") ?: handle,
            description = root.text("description"),
            statistics = PageStatistics(
                posts = root.getInt("postsCount"),
                followers = root.getInt("followersCount"),
                following = root.getInt("followsCount"),
            ),
            avatar = root.text("avatar")?.let { Image(it) },
            cover = root.text("banner")?.let { Image(it) },
            url = "$WEB_URL/profile/$handle"
        )
    }

    private fun parsePost(post: JsonNode): Post? {
        val uri = post.text("uri") ?: return null
        val rkey = uri.substringAfterLast('/')
        val handle = post.text("author.handle")
        val profileUrl = handle?.let { "$WEB_URL/profile/$it" }
        return Post(
            id = rkey,
            text = post.text("record.text").orEmpty(),
            publishedAt = post.text("record.createdAt")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            statistics = PostStatistics(
                likes = post.getInt("likeCount"),
                reposts = post.getInt("repostCount"),
                comments = post.getInt("replyCount"),
            ),
            media = post.getByPath("embed")?.let { parseMedia(it) }.orEmpty(),
            url = profileUrl?.let { "$it/post/$rkey" },
            author = handle?.let {
                Author(
                    nick = it,
                    name = post.text("author.displayName") ?: it,
                    url = profileUrl,
                    avatar = post.text("author.avatar")?.let { a -> Image(a) }
                )
            }
        )
    }

    private fun parseMedia(embed: JsonNode): List<Media> {
        val type = embed.text("\$type").orEmpty()
        return when {
            type.startsWith("app.bsky.embed.images") -> embed["images"].orEmpty().mapNotNull { image ->
                val url = image.text("fullsize") ?: return@mapNotNull null
                Image(url = url, aspectRatio = image.ratio())
            }

            type.startsWith("app.bsky.embed.video") -> listOfNotNull(
                embed.text("playlist")?.let { playlist ->
                    Video(
                        url = playlist,
                        aspectRatio = embed.ratio(),
                        thumbnail = embed.text("thumbnail")?.let { Image(it) }
                    )
                }
            )

            type.startsWith("app.bsky.embed.external") -> listOfNotNull(
                embed.text("external.thumb")?.let { Image(it) }
            )

            type.startsWith("app.bsky.embed.recordWithMedia") -> embed.getByPath("media")?.let { parseMedia(it) }.orEmpty()
            else -> emptyList()
        }
    }

    private fun JsonNode.ratio(): Double? {
        val width = getInt("aspectRatio.width") ?: return null
        val height = getInt("aspectRatio.height") ?: return null
        return if (width > 0 && height > 0) width.toDouble() / height else null
    }

    /** Text value of [path], null when absent or JSON null. */
    private fun JsonNode.text(path: String): String? {
        return getByPath(path)?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }
    }

    private fun JsonNode?.orEmpty(): List<JsonNode> = this?.toList().orEmpty()
}
