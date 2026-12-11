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
package ru.sokomishalov.skraper.provider.substack

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.parse.parseFeed
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.time.Instant

/**
 * Pure parsing of Substack archive items, the RSS channel, public profiles and urls.
 */
internal object SubstackParser {

    const val WEB_URL: String = "https://substack.com"

    fun parseArchive(json: String): List<Post> {
        return json.readJsonNodes()?.get("posts")?.mapNotNull { parsePost(it) }.orEmpty()
    }

    fun parseNextCursor(json: String): String? = json.readJsonNodes()?.text("nextCursor")

    /** Publication info out of the RSS channel; the nick is the first label of the publication host. */
    fun parsePublicationInfo(xml: String): PageInfo? {
        val feed = parseFeed(xml)
        val link = feed.link ?: return null
        return PageInfo(
            nick = runCatching { URI(link).host }.getOrNull()?.substringBefore('.')?.takeIf { it.isNotBlank() && it != "www" },
            name = feed.title,
            description = feed.description,
            avatar = feed.image?.let { Image(it) },
            url = link
        )
    }

    fun parseUserInfo(json: String): PageInfo? {
        val root = json.readJsonNodes()?.takeIf { it.isObject } ?: return null
        val handle = root.text("handle") ?: return null
        return PageInfo(
            nick = handle,
            name = root.text("name") ?: handle,
            description = root.text("bio"),
            avatar = root.text("photo_url")?.let { Image(it) },
            url = profileUrl(handle)
        )
    }

    /** Substack-hosted url of the primary (else first) publication of a public profile. */
    fun parsePrimaryPublicationUrl(json: String): String? {
        val users = json.readJsonNodes()?.get("publicationUsers")?.toList().orEmpty()
        val user = users.firstOrNull { it.get("is_primary")?.asBoolean() == true } ?: users.firstOrNull()
        val publication = user?.get("publication") ?: return null
        return publication.text("subdomain")?.let { publicationUrl(it) }
            ?: publication.text("custom_domain")?.let { "https://$it" }
    }

    /** Handle of a `substack.com/@handle` url. */
    fun parseHandle(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.host?.lowercase()?.removePrefix("www.") != "substack.com") return null
        return uri.path.orEmpty().trim('/').split('/').firstOrNull()?.takeIf { it.startsWith("@") }?.drop(1)?.takeIf { it.isNotBlank() }
    }

    /** `scheme://host` of an url. */
    fun origin(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        return if (uri?.host != null) "${uri.scheme}://${uri.host}" else url.trimEnd('/')
    }

    /** A bare name becomes `https://name.substack.com`; a full url is reduced to its origin. */
    fun publicationUrl(publication: String): String {
        return if ("://" in publication) origin(publication) else "https://${publication.trim('/')}.substack.com"
    }

    fun profileUrl(handle: String): String = "$WEB_URL/@$handle"

    private fun parsePost(item: JsonNode): Post? {
        val id = item.text("id") ?: return null
        val author = item.get("publishedBylines")?.firstOrNull()
        val authorHandle = author?.text("handle")
        return Post(
            id = id,
            text = listOfNotNull(item.text("title"), item.text("subtitle")).joinToString("\n"),
            publishedAt = item.text("post_date")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            statistics = PostStatistics(
                likes = item.getInt("reaction_count"),
                reposts = item.getInt("restacks"),
                comments = item.getInt("comment_count"),
            ),
            media = listOfNotNull<Media>(
                item.text("cover_image")?.let { Image(it) },
                item.text("podcast_url")?.let { Audio(it) },
            ),
            url = item.text("canonical_url"),
            author = authorHandle?.let {
                Author(nick = it, name = author.text("name") ?: it, url = profileUrl(it), avatar = author.text("photo_url")?.let { p -> Image(p) })
            }
        )
    }

    private fun JsonNode.text(path: String): String? {
        return getString(path)?.takeIf { it.isNotBlank() && it != "null" }
    }
}
