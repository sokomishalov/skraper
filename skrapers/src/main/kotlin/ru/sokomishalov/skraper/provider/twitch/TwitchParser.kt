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
package ru.sokomishalov.skraper.provider.twitch

import com.fasterxml.jackson.databind.JsonNode
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.model.*
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter.ISO_DATE_TIME

/**
 * Pure mapping of Twitch GQL responses to skraper models.
 */
internal object TwitchParser {

    fun parseUserVideos(json: JsonNode?): List<Post> {
        val nodes = json?.getByPath("data.user.videos.edges")?.mapNotNull { it["node"] }.orEmpty()
        return nodes.map { it.toVideoPost(author = json?.userAuthor()) }
    }

    fun parseUserClips(json: JsonNode?): List<Post> {
        val nodes = json?.getByPath("data.user.clips.edges")?.mapNotNull { it["node"] }.orEmpty()
        return nodes.map { it.toClipPost(author = json?.userAuthor()) }
    }

    fun parseGameVideos(json: JsonNode?): List<Post> {
        val nodes = json?.getFirstByPath("data.game.videos.edges")?.mapNotNull { it["node"] }.orEmpty()
        return nodes.map { it.toVideoPost(author = null) }
    }

    fun parseGameClips(json: JsonNode?): List<Post> {
        val nodes = json?.getFirstByPath("data.game.clips.edges")?.mapNotNull { it["node"] }.orEmpty()
        return nodes.map { it.toClipPost(author = null) }
    }

    fun parseUserInfo(json: JsonNode?): PageInfo? {
        return json?.run {
            PageInfo(
                nick = getString("data.user.login"),
                name = getString("data.user.displayName"),
                statistics = PageStatistics(
                    followers = getInt("data.user.followers.totalCount"),
                    posts = getInt("data.user.videos.totalCount"),
                ),
                avatar = getString("data.user.profileImageURL")?.toImage(),
                cover = getString("data.user.bannerImageURL")?.toImage()
            )
        }
    }

    fun parseGameInfo(json: JsonNode?): PageInfo? {
        return json?.getByPath("data.game")?.run {
            PageInfo(
                nick = getString("name"),
                name = getString("displayName"),
                statistics = PageStatistics(
                    followers = getInt("followersCount"),
                ),
                avatar = getString("avatarURL")?.toImage(),
                cover = getString("coverURL")?.toImage()
            )
        }
    }

    private fun JsonNode.userAuthor(): Author? {
        val login = getString("data.user.login") ?: return null
        return Author(
            nick = login,
            name = getString("data.user.displayName") ?: login,
            url = TwitchSkraper.BASE_URL.buildFullURL(path = "/$login"),
            avatar = getString("data.user.profileImageURL")?.toImage()
        )
    }

    private fun JsonNode.toVideoPost(author: Author?): Post {
        val videoUrl = TwitchSkraper.BASE_URL.buildFullURL(path = "/videos/${getString("id")}")
        return Post(
            id = getString("id").orEmpty(),
            text = getString("title"),
            publishedAt = getString("publishedAt")?.let { ISO_DATE_TIME.parse(it, Instant::from) },
            statistics = PostStatistics(
                views = getInt("viewCount"),
            ),
            media = listOf(Video(
                url = videoUrl,
                duration = getLong("lengthSeconds")?.let { Duration.ofSeconds(it) }
            )),
            url = videoUrl,
            author = author
        )
    }

    private fun JsonNode.toClipPost(author: Author?): Post {
        return Post(
            id = getString("id").orEmpty(),
            publishedAt = getString("createdAt")?.let { ISO_DATE_TIME.parse(it, Instant::from) },
            text = getString("title"),
            statistics = PostStatistics(
                views = getInt("viewCount"),
            ),
            media = listOf(Video(
                url = getFirstByPath("embedURL", "url")?.asText().orEmpty(),
                duration = getLong("durationSeconds")?.let { Duration.ofSeconds(it) }
            )),
            url = getString("url"),
            author = author
        )
    }
}
