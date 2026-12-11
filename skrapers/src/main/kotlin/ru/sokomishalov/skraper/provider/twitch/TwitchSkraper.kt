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
@file:Suppress("SameParameterValue")

package ru.sokomishalov.skraper.provider.twitch

import com.fasterxml.jackson.databind.JsonNode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.*
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.internal.consts.DEFAULT_HEADERS
import ru.sokomishalov.skraper.internal.consts.DEFAULT_POSTS_BATCH
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.internal.serialization.*
import ru.sokomishalov.skraper.internal.string.unescapeUrl
import ru.sokomishalov.skraper.model.*
import kotlin.text.Charsets.UTF_8

/**
 * @author sokomishalov
 */
open class TwitchSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val clientId = CLIENT_ID

        val isGamePath = path.removePrefix("/").startsWith("directory/game")
        val isClipsPath = "/clips" in path
        val isVideoPath = "/videos" in path

        val posts = when {
            isGamePath -> {
                val game = path.extractGameFromPath()
                when {
                    isClipsPath -> TwitchParser.parseGameClips(getGame(game = game, clientId = clientId))
                    isVideoPath -> TwitchParser.parseGameVideos(getGame(game = game, clientId = clientId))
                    else -> emptyList()
                }
            }
            else -> {
                val username = path.extractChannelFromPath()
                when {
                    isClipsPath -> TwitchParser.parseUserClips(getUser(username = username, clientId = clientId))
                    isVideoPath -> TwitchParser.parseUserVideos(getUser(username = username, clientId = clientId))
                    else -> emptyList()
                }
            }
        }

        emitBatch(posts) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val clientId = CLIENT_ID

        val isGamePath = path.removePrefix("/").startsWith("directory/game")
        return when {
            isGamePath -> TwitchParser.parseGameInfo(getGame(game = path.extractGameFromPath(), clientId = clientId))
            else -> TwitchParser.parseUserInfo(getUser(username = path.extractChannelFromPath(), clientId = clientId))
        }
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("twitch.tv")
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> {
                val clientId = CLIENT_ID

                val isClipPath = "/clip/" in media.url
                val isVideoPath = "/videos/" in media.url

                return when {
                    isClipPath -> {
                        val clipSlug = media.url.extractClipSlugFromPath()

                        val clipUrls = getClipUrls(slug = clipSlug, clientId = clientId)

                        val mp4urls = clipUrls
                            ?.getByPath("data.clip.videoQualities")
                            ?.map { it.getString("sourceURL") }
                            .orEmpty()

                        media.copy(
                            url = mp4urls.getOrNull(mp4urls.size - 2) ?: media.url
                        )
                    }

                    isVideoPath -> {
                        val videoId = media.url.extractVideoIdFromPath()

                        val tokenJson = graphRequest(
                            clientId = clientId,
                            query = videoAccessTokenRequest(videoId.toString())
                        )

                        val tokenValue = tokenJson?.getString("data.videoPlaybackAccessToken.value")
                        val tokenSig = tokenJson?.getString("data.videoPlaybackAccessToken.signature")

                        val videoMeta = client.fetchString(
                            HttpRequest(
                                url = USHER_BASE_URL.buildFullURL(
                                    path = "/${videoId}.m3u8",
                                    queryParams = mapOf(
                                        "nauth" to tokenValue,
                                        "nauthsig" to tokenSig,
                                        "allow_source" to "true"
                                    )
                                )
                            )
                        )

                        val m3u8urls = videoMeta
                            ?.lines()
                            ?.filterNot { it.startsWith("#") }
                            ?.filter { it.isNotBlank() }

                        media.copy(
                            url = m3u8urls?.lastOrNull() ?: media.url
                        )
                    }

                    else -> media
                }
            }
            else -> media
        }
    }

    private fun String.extractChannelFromPath(): String {
        return removePrefix("/")
            .substringBefore("/")
    }

    private fun String.extractGameFromPath(): String {
        return removePrefix("/")
            .removePrefix("directory/game/")
            .substringBefore("/")
            .unescapeUrl()
    }

    private fun String.extractVideoIdFromPath(): Long? {
        return substringAfterLast("/")
            .substringBefore("?")
            .toLongOrNull()
    }

    private fun String.extractClipSlugFromPath(): String {
        return substringAfterLast("/clip/")
            .substringBefore("?")
    }

    private suspend fun getGame(game: String, clientId: String): JsonNode? {
        return graphRequest(clientId = clientId, query = gameRequest(game = game, postCount = DEFAULT_POSTS_BATCH))
    }

    private suspend fun getUser(username: String, clientId: String): JsonNode? {
        return graphRequest(clientId = clientId, query = userRequest(username = username, postCount = DEFAULT_POSTS_BATCH))
    }

    private suspend fun getClipUrls(slug: String, clientId: String): JsonNode? {
        return graphRequest(clientId = clientId, query = clipRequest(slug = slug))
    }

    private suspend fun graphRequest(clientId: String, query: String): JsonNode? {
        return client.fetchJson(
            HttpRequest(
                url = GRAPH_BASE_URL,
                method = POST,
                headers = DEFAULT_HEADERS + mapOf(
                    "Client-ID" to clientId,
                    "Accept-Language" to "en-US"
                ),
                body = "{ \"query\": \"${query.replace("\n", " ").replace("\"", "\\\"")}\" }".toByteArray(UTF_8)
            )
        )
    }

    private fun gameRequest(game: String, postCount: Int): String = """
        query {
          game(name: "$game") {
            name
            displayName
            followersCount
            avatarURL(width: 300)
            coverURL
            clips(first: $postCount, criteria: { period: LAST_MONTH }) {
              edges {
                node {
                  id
                  title
                  viewCount
                  durationSeconds
                  embedURL
                  url
                  createdAt
                }
              }
            }
            videos(first: $postCount,  sort: VIEWS) {
              totalCount
              edges {
                node {
                  id
                  title
                  viewCount
                  lengthSeconds
                  publishedAt
                }
              }
            }
          }
        }
    """

    private fun userRequest(username: String, postCount: Int): String = """
        query {
          user(login: "$username") {
            login
            displayName
            profileImageURL(width: 300)
            bannerImageURL
            clips(first: $postCount, criteria: { period: LAST_MONTH }) {
              edges {
                node {
                  id
                  title
                  viewCount
                  durationSeconds
                  embedURL
                  url
                  createdAt
                }
              }
            }
            videos(first: $postCount, sort: VIEWS) {
              totalCount
              edges {
                node {
                  id
                  title
                  viewCount
                  lengthSeconds
                  publishedAt
                }
              }
            }
          }
        }
    """

    private fun clipRequest(slug: String) = """
       query {
         clip(slug: "$slug") {
           videoQualities {
             sourceURL
           }
         }
       }
    """

    private fun videoAccessTokenRequest(videoId: String) = """
        query {
          videoPlaybackAccessToken(id: "$videoId", params: {
            platform: "web",
            playerBackend: "mediaplayer",
            playerType: "site"
          }) {
            signature
            value
          }
        }
    """

    companion object {
        const val BASE_URL: String = "https://twitch.tv"
        const val GRAPH_BASE_URL: String = "https://gql.twitch.tv/gql"
        const val USHER_BASE_URL: String = "https://usher.ttvnw.net/vod"
        const val CLIENT_ID: String = "kimne78kx3ncx6brgo4mv6wki5h1ko"
    }
}