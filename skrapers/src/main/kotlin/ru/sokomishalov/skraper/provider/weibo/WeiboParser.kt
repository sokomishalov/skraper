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
package ru.sokomishalov.skraper.provider.weibo

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.htmlToText
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getByPath
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import ru.sokomishalov.skraper.model.Video
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure parsing of the `m.weibo.cn` container API (`/api/container/getIndex`) and of the visitor-cookie JSONP.
 */
internal object WeiboParser {

    private val CREATED_AT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE MMM dd HH:mm:ss Z yyyy", Locale.US)
    private val UID_IN_PATH = Regex("""^/(?:u|profile)/(\d+)|^/(\d+)/?$""")
    private val BARE_UID = Regex("""^\d+$""")
    private val JSONP_BODY = Regex("""\((\{.*})\)""", RegexOption.DOT_MATCHES_ALL)

    /** The API answers `ok:1` on success; `ok:-100` (login redirect), `0` or non-JSON mean stale visitor cookies. */
    fun isOk(json: String): Boolean = json.parse()?.getByPath("ok")?.asInt() == 1

    /** Raw `ok` value for diagnostics, null when absent or the body is not JSON. */
    fun okValue(json: String?): String? = json?.parse()?.getByPath("ok")?.asText()

    /** User id from `/u/<uid>`, `/profile/<uid>`, `/<uid>` (any weibo url) or a bare numeric id. */
    fun parseUid(path: String): String? {
        val trimmed = path.trim()
        if (BARE_UID.matches(trimmed)) return trimmed
        val urlPath = runCatching { URL(trimmed).path }.getOrNull() ?: trimmed.substringBefore('?').substringBefore('#')
        return UID_IN_PATH.find(urlPath)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
    }

    /** `SUB` / `SUBP` from the `genvisitor2` JSONP body; null when the visitor request was not granted. */
    fun parseVisitorCookies(body: String): Map<String, String>? {
        val data = JSONP_BODY.find(body)?.groupValues?.get(1)?.parse()?.get("data") ?: return null
        val sub = data.text("sub") ?: return null
        val subp = data.text("subp") ?: return null
        return mapOf("SUB" to sub, "SUBP" to subp)
    }

    /** Own posts of the timeline: cards of type 9 carrying an `mblog`. */
    fun parsePosts(json: String): List<Post> {
        val root = json.parse()?.takeIf { it.getByPath("ok")?.asInt() == 1 } ?: return emptyList()
        return root.getByPath("data.cards")?.toList().orEmpty()
            .filter { it["card_type"]?.asInt() == 9 }
            .mapNotNull { it["mblog"]?.let(::parsePost) }
    }

    /** `cardlistInfo.since_id` of the next page; the anonymous first page may not carry one. */
    fun parseNextSinceId(json: String): String? = json.parse()?.getByPath("data.cardlistInfo.since_id")?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }

    fun parsePageInfo(json: String): PageInfo? {
        val user = json.parse()?.getByPath("data.userInfo") ?: return null
        val nick = user.text("screen_name") ?: return null
        return PageInfo(
            nick = nick,
            name = nick,
            description = user.text("description"),
            statistics = PageStatistics(
                posts = user.count("statuses_count"),
                followers = user.count("followers_count"),
                following = user.count("follow_count"),
            ),
            avatar = (user.text("avatar_hd") ?: user.text("profile_image_url"))?.let { Image(it) },
            cover = user.text("cover_image_phone")?.let { Image(it) },
            url = user.text("id")?.let { profileUrl(it) },
        )
    }

    private fun parsePost(mblog: JsonNode): Post? {
        val id = mblog.text("bid") ?: mblog.text("id") ?: return null
        val user = mblog["user"]
        val uid = user?.text("id")
        val screenName = user?.text("screen_name")
        return Post(
            id = id,
            text = mblog.text("text")?.htmlToText()?.trim().orEmpty(),
            publishedAt = mblog.text("created_at")?.let(::parseDate),
            statistics = PostStatistics(
                likes = mblog.count("attitudes_count"),
                reposts = mblog.count("reposts_count"),
                comments = mblog.count("comments_count"),
            ),
            media = parseImages(mblog) + listOfNotNull(parseVideo(mblog)),
            url = "https://m.weibo.cn/status/$id",
            author = screenName?.let {
                Author(
                    nick = it,
                    name = it,
                    url = uid?.let(::profileUrl),
                    avatar = user.text("avatar_hd")?.let { a -> Image(a) },
                )
            },
        )
    }

    private fun parseImages(mblog: JsonNode): List<Media> {
        return mblog["pics"]?.toList().orEmpty().mapNotNull { pic ->
            val url = pic.text("large.url") ?: pic.text("url") ?: return@mapNotNull null
            val width = pic.getByPath("large.geo.width")?.asDouble()?.takeIf { it > 0 }
            val height = pic.getByPath("large.geo.height")?.asDouble()?.takeIf { it > 0 }
            Image(url = url, aspectRatio = if (width != null && height != null) width / height else null)
        }
    }

    private fun parseVideo(mblog: JsonNode): Video? {
        val info = mblog["page_info"]?.takeIf { it.text("type") == "video" } ?: return null
        val url = listOf("urls.mp4_720p_mp4", "media_info.stream_url_hd", "media_info.stream_url", "urls.mp4_hd_mp4", "urls.mp4_ld_mp4")
            .firstNotNullOfOrNull { info.text(it) } ?: return null
        val seconds = info.getByPath("media_info.duration")?.asDouble()?.takeIf { it > 0 }
        return Video(
            url = url,
            thumbnail = info.text("page_pic.url")?.let { Image(it) },
            duration = seconds?.let { Duration.ofMillis((it * 1000).toLong()) },
        )
    }

    private fun parseDate(value: String): Instant? {
        return runCatching { OffsetDateTime.parse(value, CREATED_AT).toInstant() }.getOrNull()
    }

    private fun profileUrl(uid: String) = "https://m.weibo.cn/u/$uid"

    private fun String.parse(): JsonNode? = runCatching { readJsonNodes() }.getOrNull()

    private fun JsonNode.text(path: String): String? {
        return getByPath(path)?.takeUnless { it.isNull }?.asText()?.takeIf { it.isNotBlank() }
    }

    /** Counts come as numbers or compact strings such as `"8259.3万"`. */
    private fun JsonNode.count(path: String): Int? {
        return text(path)?.parseCompactCount()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
    }
}
