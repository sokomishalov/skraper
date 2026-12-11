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
package ru.sokomishalov.skraper.provider.twitter

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.parse.extractJsonAfter
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.unescapeJsString
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getLong
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import ru.sokomishalov.skraper.model.Video
import java.time.Duration
import java.time.Instant

/**
 * Parses the logged-out x.com SSR page: Relay query results are streamed inside `<script>` bodies as
 * JS-escaped JSON strings (`value:"{\"data\":{...}}"`).
 */
internal object TwitterParser {

    private const val BASE_URL = "https://x.com"
    private const val DATA_PREFIX = "{\"data\":"
    private val TWEET_KEYS = setOf("tweet_results", "tweet_result_by_rest_id")

    /** Tweets of a profile (`/<user>`) or status (`/<user>/status/<id>`) page, deduplicated by id, in page order. */
    fun parsePosts(document: Document?, username: String? = null): List<Post> {
        document ?: return emptyList()
        val tweets = ArrayList<JsonNode>()
        relayResults(document).forEach { collectTweets(it, tweets) }
        return tweets
            .distinctBy { it.str("rest_id") }
            .map { it.toPost(username) }
    }

    /** Profile from the `UserByScreenName` result, falling back to a tweet author and then to og tags. */
    fun parsePageInfo(document: Document?, username: String? = null): PageInfo? {
        document ?: return null
        val roots = relayResults(document)
        val tweets = ArrayList<JsonNode>().apply { roots.forEach { collectTweets(it, this) } }
        val user = (roots.mapNotNull { it.getByPath("data.user_result_by_screen_name.result") } +
            tweets.mapNotNull { it.getByPath("core.user_results.result") })
            .filter { it.str("core.screen_name") != null }
            .filter { username == null || it.str("core.screen_name").equals(username, ignoreCase = true) }
            .maxByOrNull { it.size() }

        val og = document.openGraph()
        if (user == null) return og.toPageInfo(username)

        val nick = user.str("core.screen_name")
        return PageInfo(
            nick = nick,
            name = user.str("core.name") ?: nick,
            description = user.str("profile_bio.description") ?: og["description"],
            statistics = PageStatistics(
                posts = user.getInt("tweet_counts.tweets"),
                followers = user.getInt("relationship_counts.followers"),
                following = user.getInt("relationship_counts.following"),
            ),
            avatar = user.avatarUrl()?.let { Image(it) },
            cover = user.str("banner.image_url")?.let { Image(it) },
            url = og["url"] ?: "$BASE_URL/$nick"
        )
    }

    private fun relayResults(document: Document): List<JsonNode> {
        return document.select("script").flatMap { script ->
            val body = script.data()
            if ("\\\"data\\\":" !in body) return@flatMap emptyList()
            val unescaped = body.unescapeJsString()
            val results = ArrayList<JsonNode>()
            var idx = unescaped.indexOf(DATA_PREFIX)
            while (idx >= 0) {
                unescaped.substring(idx).extractJsonAfter("")
                    ?.let { runCatching { it.readJsonNodes() }.getOrNull() }
                    ?.let { results.add(it) }
                idx = unescaped.indexOf(DATA_PREFIX, idx + DATA_PREFIX.length)
            }
            results
        }
    }

    /** Collects `tweet_results.result` nodes without descending into them (quoted tweets stay nested). */
    private fun collectTweets(node: JsonNode, out: MutableList<JsonNode>) {
        when {
            node.isObject -> node.fieldNames().asSequence().toList().forEach { key ->
                val child = node[key]
                val tweet = if (key in TWEET_KEYS) child["result"]?.unwrapTweet() else null
                when {
                    tweet != null -> out.add(tweet)
                    else -> collectTweets(child, out)
                }
            }
            node.isArray -> node.forEach { collectTweets(it, out) }
        }
    }

    private fun JsonNode.unwrapTweet(): JsonNode? {
        val tweet = if (str("__typename") == "TweetWithVisibilityResults") get("tweet") else this
        return tweet?.takeIf { it.str("rest_id") != null && it.str("details.full_text") != null }
    }

    private fun JsonNode.toPost(username: String?): Post {
        val id = str("rest_id").orEmpty()
        val user = getByPath("core.user_results.result")
        val nick = user?.str("core.screen_name") ?: username
        return Post(
            id = id,
            text = tweetText(),
            publishedAt = getLong("details.created_at_ms")?.let { Instant.ofEpochMilli(it) },
            statistics = PostStatistics(
                likes = getInt("counts.favorite_count"),
                reposts = getInt("counts.retweet_count"),
                comments = getInt("counts.reply_count"),
                views = str("views.count")?.toIntOrNull(),
            ),
            media = tweetMedia(),
            url = "$BASE_URL/${nick ?: "i"}/status/$id",
            author = nick?.let {
                Author(
                    nick = it,
                    name = user?.str("core.name") ?: it,
                    url = "$BASE_URL/$it",
                    avatar = user?.avatarUrl()?.let { url -> Image(url) }
                )
            }
        )
    }

    /** `full_text` cut to `display_text_range` (code points; drops the trailing media link) with t.co links expanded. */
    private fun JsonNode.tweetText(): String? {
        val text = str("details.full_text")
            ?.replace("&lt;", "<")
            ?.replace("&gt;", ">")
            ?.replace("&amp;", "&")
            ?: return null
        val range = getByPath("details.display_text_range")?.takeIf { it.isArray && it.size() == 2 }
        val visible = range?.let { text.codePointSlice(it[0].asInt(), it[1].asInt()) } ?: text
        return get("url_entities")
            ?.fold(visible) { acc, entity ->
                val short = entity.str("url")
                val expanded = entity.str("expanded_url")
                if (short.isNullOrBlank() || expanded.isNullOrBlank()) acc else acc.replace(short, expanded)
            }
            ?: visible
    }

    private fun JsonNode.tweetMedia(): List<Media> {
        return get("media_entities2")?.mapNotNull { entity ->
            val cover = entity.str("media_url_https") ?: return@mapNotNull null
            val width = entity.getInt("original_info.width")
            val height = entity.getInt("original_info.height")
            val aspectRatio = if (width != null && height != null && height > 0) width.toDouble() / height else null
            when (entity.str("type")) {
                "video", "animated_gif" -> {
                    val mp4 = entity.getByPath("video_info.variants")
                        ?.filter { it.str("content_type") == "video/mp4" }
                        ?.maxByOrNull { it.getLong("bitrate") ?: 0L }
                        ?.str("url")
                    Video(
                        url = mp4 ?: entity.str("expanded_url") ?: cover,
                        aspectRatio = aspectRatio,
                        thumbnail = Image(url = cover, aspectRatio = aspectRatio),
                        duration = entity.getLong("video_info.duration_millis")?.let { Duration.ofMillis(it) }
                    )
                }
                else -> Image(url = cover, aspectRatio = aspectRatio)
            }
        }.orEmpty()
    }

    /** `_normal` avatars are 48x48; the same path serves `_400x400`. */
    private fun JsonNode.avatarUrl(): String? = str("avatar.image_url")?.replace("_normal.", "_400x400.")

    /** og-only fallback: title is `<name> (@<nick>) on X`. */
    private fun Map<String, String>.toPageInfo(username: String?): PageInfo? {
        val title = this["title"] ?: return null
        val nick = title.substringAfter("(@", "").substringBefore(")").ifBlank { username }
        return PageInfo(
            nick = nick,
            name = title.substringBefore(" (@").ifBlank { nick },
            description = this["description"],
            cover = this["image"]?.let { Image(it) },
            url = this["url"] ?: nick?.let { "$BASE_URL/$it" }
        )
    }

    /** Like `getString`, but explicit JSON `null` and blank values count as absent (never the literal "null"). */
    private fun JsonNode.str(path: String): String? {
        return getByPath(path)?.takeUnless { it.isNull || it.isContainerNode }?.asText()?.takeUnless { it.isBlank() }
    }

    private fun String.codePointSlice(start: Int, end: Int): String {
        val count = codePointCount(0, length)
        val from = start.coerceIn(0, count)
        val to = end.coerceIn(from, count)
        return substring(offsetByCodePoints(0, from), offsetByCodePoints(0, to))
    }
}
