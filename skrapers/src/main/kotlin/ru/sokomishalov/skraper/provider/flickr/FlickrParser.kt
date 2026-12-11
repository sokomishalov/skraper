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
package ru.sokomishalov.skraper.provider.flickr

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.model.*
import java.time.Instant

/**
 * Pure mapping of Flickr REST API (`format=json&nojsoncallback=1`) responses to skraper models.
 */
internal object FlickrParser {

    private const val WEB_URL = "https://www.flickr.com"
    private const val MAX_ANONYMOUS_WIDTH = 1024

    private val SITE_KEY_REGEX = Regex("""site_key\s*=\s*"([0-9a-f]{16,})"""")

    /**
     * The public site API key flickr.com embeds in its pages (`root.YUI_config.flickr.api.site_key = "..."`).
     * It rotates (roughly hourly), so it is discovered at runtime.
     */
    fun parseSiteKey(html: String?): String? {
        return html?.let { SITE_KEY_REGEX.find(it) }?.groupValues?.get(1)
    }

    /**
     * True for the `Invalid API Key` (code 100) failure, i.e. the cached site key went stale.
     */
    fun isInvalidKey(response: JsonNode?): Boolean {
        return response?.getString("stat") == "fail" && response.getInt("code") == 100
    }

    /**
     * NSID from a `flickr.urls.lookupUser` response.
     */
    fun parseUserId(lookup: JsonNode?): String? {
        return lookup?.getString("user.id")
    }

    /**
     * Posts from a `flickr.people.getPhotos` / `flickr.photos.search` response.
     */
    fun parsePosts(photos: JsonNode?): List<Post> {
        return photos?.get("photos")?.get("photo")?.toList().orEmpty().map { it.toPost() }
    }

    /**
     * Page info from a `flickr.people.getInfo` response.
     */
    fun parsePageInfo(personJson: JsonNode?): PageInfo? {
        if (personJson == null) return null

        val iconFarm = personJson.getInt("person.iconfarm")
        val iconServer = personJson.getString("person.iconserver")
        val personNsid = personJson.getString("person.nsid")

        return PageInfo(
            nick = personJson.getString("person.path_alias")?.takeIf { it.isNotBlank() }
                ?: personJson.getString("person.username._content"),
            name = personJson.getString("person.realname._content")?.takeIf { it.isNotBlank() }
                ?: personJson.getString("person.username._content"),
            description = personJson.getString("person.description._content"),
            statistics = PageStatistics(
                posts = personJson.getString("person.photos.count._content")?.toIntOrNull(),
            ),
            avatar = iconServer?.takeIf { it != "0" }?.let {
                "https://farm${iconFarm}.staticflickr.com/${iconServer}/buddyicons/${personNsid}_r.jpg"
            }?.toImage(),
            cover = personJson.getString("person.coverphoto_url.h")?.toImage()
                ?: personJson.getString("person.coverphoto_url.l")?.toImage()
        )
    }

    /**
     * The largest downloadable size of a `flickr.photos.getSizes` response applied to [media], null when the response
     * has no sizes. Sizes wider than [MAX_ANONYMOUS_WIDTH] ("Large 1600" and up, up to the original) are answered with
     * HTTP 429 by the CDN to anonymous clients, so they are skipped.
     */
    fun parseBestSize(sizes: JsonNode?, media: Image): Image? {
        val all = sizes?.get("sizes")?.get("size")?.toList().orEmpty()
        val best = all.lastOrNull { (it.getString("width")?.toIntOrNull() ?: Int.MAX_VALUE) <= MAX_ANONYMOUS_WIDTH }
            ?: all.firstOrNull()
            ?: return null
        return media.copy(
            url = best.getString("source").orEmpty(),
            aspectRatio = run {
                val w = best.getString("width")?.toIntOrNull()
                val h = best.getString("height")?.toIntOrNull()
                if (w != null && h != null && h != 0) w.toDouble() / h.toDouble() else null
            }
        )
    }

    private fun JsonNode.toPost(): Post {
        val id = getString("id").orEmpty()
        val owner = getString("owner")?.takeIf { it.isNotBlank() }
        return Post(
            id = id,
            text = run {
                val title = getString("title").orEmpty()
                val description = getString("description._content").orEmpty()
                "${title}\n\n${description}".trim()
            },
            publishedAt = getString("dateupload")?.toLongOrNull()?.let { Instant.ofEpochSecond(it) },
            statistics = PostStatistics(
                likes = getString("count_faves")?.toIntOrNull(),
                comments = getString("count_comments")?.toIntOrNull(),
                views = getString("views")?.toIntOrNull(),
            ),
            media = listOf(
                Image(
                    url = (getString("url_l") ?: getString("url_m") ?: getString("url_s")).orEmpty(),
                    aspectRatio = run {
                        val w = (getInt("width_l") ?: getInt("width_m") ?: getInt("width_s"))
                        val h = (getInt("height_l") ?: getInt("height_m") ?: getInt("height_s"))
                        w / h
                    }
                )
            ),
            url = owner?.let { "$WEB_URL/photos/$it/$id/" },
            author = owner?.let { Author(nick = it, url = "$WEB_URL/people/$it/") }
        )
    }
}
