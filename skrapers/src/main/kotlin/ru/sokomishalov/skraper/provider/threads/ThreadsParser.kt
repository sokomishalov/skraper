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
package ru.sokomishalov.skraper.provider.threads

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.Jsoup
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.serialization.getLong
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
import java.net.URI
import java.time.Instant

/**
 * Pure parsing of the Threads web app: the anonymous profile shell (LSD token, user id, bundle urls, Open Graph profile),
 * the `rsrc.php` JS bundles (relay operation doc ids and their relay-provider flags) and the profile feed GraphQL json.
 */
internal object ThreadsParser {

    const val WEB_URL = "https://www.threads.com"

    /** A persisted GraphQL operation: its doc id and the `Barcelona<Name>.relayprovider` flag names its query needs. */
    data class Operation(val docId: String, val flags: List<String>)

    data class FeedPage(val posts: List<Post>, val nextCursor: String?)

    private val LSD_REGEX = Regex(""""LSD",\[],\{"token":"([^"]+)"""")
    private const val SELF_PROFILE_MARKER = "\"is_self_profile\""
    private const val USER_ID_WINDOW = 1000
    private val USER_ID_REGEX = Regex(""""user_id":"(\d+)"""")
    private val BUNDLE_REGEX = Regex("""https:(?:\\*/){2}static\.cdninstagram\.com(?:\\*/[\w.\-]+)+?\.js""")
    private val RELAY_PROVIDER_REGEX = Regex(""""Barcelona(\w+)\.relayprovider"""")
    private val TITLE_REGEX = Regex("""^(.*?)\s*\(@([^)\s]+)\)""")
    private val FOLLOWERS_REGEX = Regex("""([\d.,]+\s*[KMB]?)\s+Followers?""", RegexOption.IGNORE_CASE)
    private val THREADS_COUNT_REGEX = Regex("""([\d.,]+\s*[KMB]?)\s+Threads?""", RegexOption.IGNORE_CASE)
    private val BIO_SUFFIX_REGEX = Regex("""\s*See the latest conversations with @\S+$""")
    private const val SEPARATOR = "•"

    /** `/@zuck`, `zuck`, `/@zuck/post/x` or a full threads.com/threads.net url -> `https://www.threads.com/@zuck`. */
    fun profileUrl(path: String): String = "$WEB_URL/@${username(path)}"

    fun username(path: String): String {
        val raw = if ("://" in path) runCatching { URI(path).path }.getOrNull().orEmpty() else path.substringBefore('?')
        return raw.trim('/').substringBefore('/').removePrefix("@")
    }

    fun parseLsd(html: String): String? = LSD_REGEX.find(html)?.groupValues?.get(1)

    /**
     * The numeric Threads user id from the profile route props (rendered only for navigation requests):
     * the `"user_id"` nearest to the first `"is_self_profile"` prop, within [USER_ID_WINDOW] chars either side.
     */
    fun parseUserId(html: String): String? {
        val marker = html.indexOf(SELF_PROFILE_MARKER).takeIf { it >= 0 } ?: return null
        val from = maxOf(0, marker - USER_ID_WINDOW)
        val window = html.substring(from, minOf(html.length, marker + SELF_PROFILE_MARKER.length + USER_ID_WINDOW))
        return USER_ID_REGEX.findAll(window)
            .minByOrNull { kotlin.math.abs(from + it.range.first - marker) }
            ?.groupValues
            ?.get(1)
    }

    /** Distinct `static.cdninstagram.com/rsrc.php/…js` urls in page order, whatever JSON escaping they carry in the shell. */
    fun parseBundleUrls(html: String): List<String> {
        return BUNDLE_REGEX.findAll(html)
            .map { it.value.replace("\\", "") }
            .distinct()
            .toList()
    }

    /**
     * `__d("<operation>_threadsRelayOperation",[],(function(…){a.exports="<doc id>"}),null)` gives the doc id;
     * the dependency list of `__d("<operation>.threads.graphql",[…]` names the relay providers the query reads.
     */
    fun parseOperation(js: String, operation: String): Operation? {
        val docId = Regex("""__d\("${Regex.escape(operation)}_threadsRelayOperation"[\s\S]{0,300}?exports\s*=\s*"(\d+)"""")
            .find(js)
            ?.groupValues
            ?.get(1)
            ?: return null
        val graphqlStart = js.indexOf("__d(\"$operation.threads.graphql\",[")
        val flags = if (graphqlStart < 0) {
            emptyList()
        } else {
            val depsEnd = js.indexOf(']', graphqlStart).takeIf { it > 0 } ?: js.length
            RELAY_PROVIDER_REGEX.findAll(js.substring(graphqlStart, depsEnd)).map { it.groupValues[1] }.distinct().toList()
        }
        return Operation(docId = docId, flags = flags)
    }

    /** GraphQL `errors[].message`; empty for a successful response or a non-JSON body. */
    fun parseErrors(json: String): List<String> {
        val root = runCatching { json.readJsonNodes() }.getOrNull() ?: return emptyList()
        return root.get("errors")?.mapNotNull { it.getString("message") }.orEmpty()
    }

    fun parseFeed(json: String): FeedPage? {
        val root = runCatching { json.readJsonNodes() }.getOrNull() ?: return null
        val mediaData = root.at("/data/mediaData").takeIf { it.isObject } ?: return null
        val posts = mediaData.get("edges")
            ?.flatMap { edge -> edge.at("/node/thread_items").toList() }
            ?.mapNotNull { item -> item.get("post")?.toPost() }
            .orEmpty()
        val pageInfo = mediaData.get("page_info")
        val cursor = pageInfo?.getString("end_cursor")
            ?.takeIf { pageInfo.get("has_next_page")?.asBoolean() == true && it.isNotBlank() && it != "null" }
        return FeedPage(posts = posts, nextCursor = cursor)
    }

    /**
     * Open Graph of the profile shell: `og:title` = `Name (@nick) • Threads, Say more`,
     * `og:description` = `5.8M Followers • 182 Threads • <bio> See the latest conversations with @nick.`
     */
    fun parsePageInfo(html: String): PageInfo? {
        val og = Jsoup.parse(html).openGraph()
        val match = og["title"]?.let { TITLE_REGEX.find(it) } ?: return null
        val nick = match.groupValues[2]
        val description = og["description"].orEmpty()
        val bio = description
            .split(SEPARATOR)
            .map { it.trim() }
            .filterNot { FOLLOWERS_REGEX.matches(it) || THREADS_COUNT_REGEX.matches(it) }
            .joinToString(" $SEPARATOR ")
            .replace(BIO_SUFFIX_REGEX, "")
            .trim()
            .ifBlank { null }

        return PageInfo(
            nick = nick,
            name = match.groupValues[1].ifBlank { nick },
            description = bio,
            statistics = PageStatistics(
                followers = FOLLOWERS_REGEX.find(description)?.groupValues?.get(1)?.parseCompactCount()?.toInt(),
                posts = THREADS_COUNT_REGEX.find(description)?.groupValues?.get(1)?.parseCompactCount()?.toInt(),
            ),
            avatar = og["image"]?.let { Image(url = it) },
            url = "$WEB_URL/@$nick",
        )
    }

    private fun JsonNode.toPost(): Post? {
        val id = getString("pk")?.takeIf { it.isNotBlank() } ?: return null
        val nick = getString("user.username")
        val info = get("text_post_app_info")
        return Post(
            id = id,
            text = getString("caption.text").orEmpty(),
            publishedAt = getLong("taken_at")?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = intOrNull("like_count"),
                reposts = info?.intOrNull("repost_count"),
                comments = info?.intOrNull("direct_reply_count"),
            ),
            media = media(),
            url = nick?.let { n -> getString("code")?.let { "$WEB_URL/@$n/post/$it" } },
            author = nick?.let {
                Author(
                    nick = it,
                    name = getString("user.full_name")?.ifBlank { null } ?: it,
                    url = "$WEB_URL/@$it",
                    avatar = getString("user.profile_pic_url")?.let { url -> Image(url = url) },
                )
            },
        )
    }

    private fun JsonNode.media(): List<Media> {
        val carousel = get("carousel_media")?.takeIf { it.isArray && it.size() > 0 }
        return carousel?.mapNotNull { it.singleMedia() } ?: listOfNotNull(singleMedia())
    }

    private fun JsonNode.singleMedia(): Media? {
        val aspectRatio = aspectRatio()
        val image = at("/image_versions2/candidates/0/url").textOrNull()?.let { Image(url = it, aspectRatio = aspectRatio) }
        val video = at("/video_versions/0/url").textOrNull()
        return when {
            video != null -> Video(url = video, aspectRatio = aspectRatio, thumbnail = image)
            else -> image
        }
    }

    private fun JsonNode.aspectRatio(): Double? {
        val width = get("original_width")?.asDouble()?.takeIf { it > 0 } ?: return null
        val height = get("original_height")?.asDouble()?.takeIf { it > 0 } ?: return null
        return width / height
    }

    private fun JsonNode.intOrNull(field: String): Int? = get(field)?.takeIf { it.isNumber }?.asInt()

    private fun JsonNode.textOrNull(): String? = takeIf { it.isTextual }?.asText()?.takeIf { it.isNotBlank() }
}
