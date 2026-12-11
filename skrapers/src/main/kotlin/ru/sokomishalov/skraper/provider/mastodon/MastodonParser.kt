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
package ru.sokomishalov.skraper.provider.mastodon

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.getDouble
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Audio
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
 * Pure parsing of the Mastodon REST API JSON (`/api/v1/instance`, `accounts/lookup`, statuses and tag timelines).
 */
internal object MastodonParser {

    /** `/api/v1/instance` answers with a JSON object carrying `uri` (every Mastodon-compatible server does). */
    fun isInstance(json: String): Boolean {
        val root = json.parse() ?: return false
        return root.isObject && root.text("uri") != null
    }

    fun parseAccountId(json: String): String? = json.parse()?.text("id")

    /**
     * Statuses of an account or tag timeline. Reblogs (`reblog != null`) are skipped:
     * only the account's own statuses are returned. Replies are not filtered here: [MastodonSkraper] asks the user timeline
     * to exclude them (`exclude_replies`), tag timelines may contain them.
     */
    fun parsePosts(json: String): List<Post> {
        val root = json.parse()?.takeIf { it.isArray } ?: return emptyList()
        return root
            .filter { it["reblog"]?.isNull != false }
            .mapNotNull { parsePost(it) }
    }

    /** Id of the last raw status of the page (reblogs included): the `max_id` of the next page. */
    fun parseLastId(json: String): String? {
        val root = json.parse()?.takeIf { it.isArray } ?: return null
        return root.lastOrNull()?.text("id")
    }

    fun parsePageInfo(json: String): PageInfo? {
        val root = json.parse() ?: return null
        val nick = root.text("username") ?: return null
        return PageInfo(
            nick = nick,
            name = root.text("display_name") ?: nick,
            description = root.text("note")?.htmlToText(),
            statistics = PageStatistics(
                posts = root.getInt("statuses_count"),
                followers = root.getInt("followers_count"),
                following = root.getInt("following_count"),
            ),
            avatar = root.text("avatar")?.let { Image(it) },
            cover = root.text("header")?.let { Image(it) },
            url = root.text("url")
        )
    }

    private fun parsePost(status: JsonNode): Post? {
        val id = status.text("id") ?: return null
        val acct = status.text("account.acct")
        return Post(
            id = id,
            text = status.text("content")?.htmlToText().orEmpty(),
            publishedAt = status.text("created_at")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            statistics = PostStatistics(
                likes = status.getInt("favourites_count"),
                reposts = status.getInt("reblogs_count"),
                comments = status.getInt("replies_count"),
            ),
            media = status["media_attachments"]?.toList().orEmpty().mapNotNull { parseMedia(it) },
            url = status.text("url"),
            author = acct?.let {
                Author(
                    nick = it,
                    name = status.text("account.display_name") ?: it,
                    url = status.text("account.url"),
                    avatar = status.text("account.avatar")?.let { a -> Image(a) }
                )
            }
        )
    }

    private fun parseMedia(attachment: JsonNode): Media? {
        val url = attachment.text("url") ?: return null
        val ratio = attachment.getDouble("meta.original.aspect")?.takeIf { it > 0 }
        val duration = attachment.getDouble("meta.original.duration")?.takeIf { it > 0 }?.let { Duration.ofMillis((it * 1000).toLong()) }
        return when (attachment.text("type")) {
            "image" -> Image(url = url, aspectRatio = ratio)
            "video", "gifv" -> Video(
                url = url,
                aspectRatio = ratio,
                thumbnail = attachment.text("preview_url")?.let { Image(it) },
                duration = duration
            )

            "audio" -> Audio(url = url, duration = duration)
            else -> null
        }
    }

    private fun String.parse(): JsonNode? = runCatching { readJsonNodes() }.getOrNull()

    /** Text value of [path], null when absent or JSON null. */
    private fun JsonNode.text(path: String): String? {
        return getByPath(path)?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }
    }
}
