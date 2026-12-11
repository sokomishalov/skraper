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
package ru.sokomishalov.skraper.provider.soundcloud

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.serialization.getInt
import ru.sokomishalov.skraper.internal.serialization.getLong
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.PageStatistics
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.PostStatistics
import java.net.URI
import java.time.Duration
import java.time.Instant

/**
 * Pure parsing of the SoundCloud web app (client id discovery) and api-v2 responses.
 */
internal object SoundCloudParser {

    const val WEB_URL: String = "https://soundcloud.com"

    /** A transcoding of a track to ask for the stream url, with the token the stream request needs. */
    data class StreamSource(val transcodingUrl: String, val trackAuthorization: String?)

    private val SCRIPT_REGEX = Regex("""https://a-v2\.sndcdn\.com/assets/[^"'\s]+\.js""")
    private val CLIENT_ID_REGEX = Regex("""client_id\s*[:=]\s*"([A-Za-z0-9]{32})"""")

    fun parseScriptUrls(html: String): List<String> = SCRIPT_REGEX.findAll(html).map { it.value }.distinct().toList()

    fun parseClientId(script: String): String? = CLIENT_ID_REGEX.find(script)?.groupValues?.get(1)

    /** `/<user>`, `<user>/tracks` or any soundcloud url of the user (or of one of his tracks) to the profile url. */
    fun profileUrl(path: String): String {
        val raw = if ("://" in path) runCatching { URI(path).path }.getOrNull().orEmpty() else path.substringBefore('?')
        return "$WEB_URL/${raw.trim('/').substringBefore('/')}"
    }

    fun parseUserId(json: String): Long? = json.readJsonNodes()?.takeIf { it.isUser() }?.getLong("id")

    fun parseUser(json: String): PageInfo? {
        val user = json.readJsonNodes()?.takeIf { it.isUser() } ?: return null
        val nick = user.text("permalink") ?: return null
        return PageInfo(
            nick = nick,
            name = user.text("username") ?: nick,
            description = user.text("description"),
            statistics = PageStatistics(
                posts = user.getInt("track_count"),
                followers = user.getInt("followers_count"),
                following = user.getInt("followings_count"),
            ),
            avatar = user.text("avatar_url")?.let { Image(it) },
            url = user.text("permalink_url")
        )
    }

    fun parseTracks(json: String): List<Post> {
        return json.readJsonNodes()?.get("collection")?.toList().orEmpty().mapNotNull { parseTrack(it) }
    }

    /** Ready url of the next page (it has no `client_id`). */
    fun parseNextHref(json: String): String? = json.readJsonNodes()?.text("next_href")

    /** Progressive mp3 if present, hls otherwise. */
    fun parseStreamSource(trackJson: String): StreamSource? {
        val track = trackJson.readJsonNodes() ?: return null
        val transcodings = track.get("media")?.get("transcodings")?.toList().orEmpty()
        val chosen = PROTOCOLS.firstNotNullOfOrNull { protocol ->
            transcodings.firstOrNull { it.text("format.protocol") == protocol && it.text("url") != null }
        } ?: return null
        return StreamSource(chosen.text("url")!!, track.text("track_authorization"))
    }

    fun parseStreamUrl(json: String): String? = json.readJsonNodes()?.text("url")

    private fun parseTrack(track: JsonNode): Post? {
        val id = track.text("id") ?: return null
        val url = track.text("permalink_url")
        val user = track.get("user")
        return Post(
            id = id,
            text = listOfNotNull(track.text("title"), track.text("description")).joinToString("\n"),
            publishedAt = track.text("created_at")?.let { runCatching { Instant.parse(it) }.getOrNull() },
            statistics = PostStatistics(
                likes = track.getInt("likes_count"),
                reposts = track.getInt("reposts_count"),
                comments = track.getInt("comment_count"),
                views = track.getInt("playback_count"),
            ),
            media = listOfNotNull(url?.let { Audio(it, (track.getLong("full_duration") ?: track.getLong("duration"))?.let { ms -> Duration.ofMillis(ms) }) }),
            url = url,
            author = user?.text("permalink")?.let { nick ->
                Author(nick = nick, name = user.text("username") ?: nick, url = user.text("permalink_url"), avatar = user.text("avatar_url")?.let { Image(it) })
            }
        )
    }

    private fun JsonNode.isUser(): Boolean = text("kind") == "user"

    private fun JsonNode.text(path: String): String? = getString(path)?.takeIf { it.isNotBlank() && it != "null" }

    private val PROTOCOLS = listOf("progressive", "hls")
}
