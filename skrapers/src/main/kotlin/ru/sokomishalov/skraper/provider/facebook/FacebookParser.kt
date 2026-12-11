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
package ru.sokomishalov.skraper.provider.facebook

import org.jsoup.Jsoup
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.internal.parse.parseCompactCount
import ru.sokomishalov.skraper.internal.parse.unescapeJsString
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.time.Instant

/**
 * Pure parsing of the logged-out Facebook page HTML (a relay-store blob embedded in script tags).
 */
internal object FacebookParser {

    private const val BASE_URL = "https://www.facebook.com"

    private val STORY_ANCHOR = Regex(""""post_id":"(\d+)","creation_time":(\d+)""")
    private val MESSAGE = Regex(""""message":\{"text":"((?:[^"\\]|\\.)*)"""")
    private val POST_URL = Regex(""""url":"(https:\\/\\/www\.facebook\.com\\/[^"\\]+\\/(?:posts|videos|reel|photos)\\/[^"]+)"""")
    private val REACTIONS = Regex(""""reaction_count":\{"count":(\d+)""")
    private val COMMENTS = Regex(""""comments":\{"total_count":(\d+)""")
    private val SHARES = Regex(""""share_count":\{"count":(\d+)""")
    private val OWNER_NAME = Regex(""""actors":\[\{"__typename":"\w+","name":"((?:[^"\\]|\\.)*)"""")
    private val PHOTO = Regex(""""viewer_image":\{"height":(\d+),"width":(\d+)\}.{0,300}?"photo_image":\{"uri":"((?:[^"\\]|\\.)*)"""")
    private val FOLLOWERS = Regex("""([\d.,]+\s?[KMB]?)\s+followers""", RegexOption.IGNORE_CASE)

    /** Posts embedded in the page html. A logged-out page carries only the latest story. */
    fun parsePosts(html: String): List<Post> {
        val anchors = STORY_ANCHOR.findAll(html).toList()
        val posts = LinkedHashMap<String, Post>()
        anchors.forEachIndexed { index, anchor ->
            val id = anchor.groupValues[1]
            if (id in posts) return@forEachIndexed
            val end = anchors.drop(index + 1).firstOrNull { it.groupValues[1] != id }?.range?.first ?: html.length
            parseStory(id, anchor.groupValues[2].toLong(), html.substring(anchor.range.first, end))?.let { posts[id] = it }
        }
        return posts.values.toList()
    }

    fun parsePageInfo(html: String): PageInfo? {
        val og = Jsoup.parse(html).openGraph()
        val title = og["title"] ?: return null
        val url = og["url"]?.trimEnd('/')
        val description = og["description"]
        return PageInfo(
            nick = url?.substringAfterLast('/')?.takeIf { it.isNotBlank() },
            name = title,
            description = description?.substringAfter("talking about this. ", "")?.lines()?.joinToString("\n") { it.trim() }?.trim()?.takeIf { it.isNotBlank() },
            statistics = description?.let { FOLLOWERS.find(it)?.groupValues?.get(1)?.parseCompactCount() }?.let { PageStatistics(followers = it.toInt()) },
            avatar = og["image"]?.let { Image(url = it) },
            url = url
        )
    }

    private fun parseStory(id: String, createdAt: Long, window: String): Post? {
        val text = MESSAGE.find(window)?.groupValues?.get(1)?.unescapeJsString()
        val photo = PHOTO.find(window)
        val media = listOfNotNull(photo?.let {
            val (height, width, uri) = it.destructured
            Image(url = uri.unescapeJsString(), aspectRatio = width.toDouble() / height.toDouble())
        })
        if (text == null && media.isEmpty()) return null

        val url = POST_URL.find(window)?.groupValues?.get(1)?.unescapeJsString()
        val nick = url?.removePrefix("$BASE_URL/")?.substringBefore('/')
        return Post(
            id = id,
            text = text.orEmpty(),
            publishedAt = Instant.ofEpochSecond(createdAt),
            statistics = PostStatistics(
                likes = REACTIONS.find(window)?.groupValues?.get(1)?.toIntOrNull(),
                comments = COMMENTS.find(window)?.groupValues?.get(1)?.toIntOrNull(),
                reposts = SHARES.find(window)?.groupValues?.get(1)?.toIntOrNull(),
            ),
            media = media,
            url = url,
            author = nick?.let { Author(nick = it, name = OWNER_NAME.find(window)?.groupValues?.get(1)?.unescapeJsString() ?: it, url = "$BASE_URL/$it") }
        )
    }
}
