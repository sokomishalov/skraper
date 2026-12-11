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
package ru.sokomishalov.skraper.provider.instagram

import com.fasterxml.jackson.databind.JsonNode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchJson
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*


/**
 * @author sokomishalov
 */
open class InstagramSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val nodes = fetchJsonNodes(path)

        emitBatch(InstagramParser.parsePosts(nodes, isTag = path.isTagPath())) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        if (!path.isTagPath()) {
            val profile = try {
                client.fetchDocument(HttpRequest(url = PROFILE_BASE_URL.buildFullURL(path = path.substringBefore("?")), headers = CRAWLER_HEADERS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            InstagramParser.parseProfilePage(profile)?.let { return it }
        }

        val nodes = fetchJsonNodes(path)

        return InstagramParser.parsePageInfo(nodes, isTag = path.isTagPath())
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches("instagram.com")
    }

    override suspend fun resolve(media: Media): Media {
        return client.fetchOpenGraphMedia(media)
    }

    private fun String.isTagPath() = "explore/tags/" in this

    private suspend fun fetchJsonNodes(path: String): JsonNode? {
        val request = when {
            path.isTagPath() -> {
                val tag = path.substringAfter("/explore/tags/").substringBefore("/")

                HttpRequest(
                    url = INFO_BASE_URL.buildFullURL(
                        path = "api/v1/tags/logged_out_web_info/",
                        queryParams = mapOf("tag_name" to tag)
                    ),
                    headers = API_HEADERS
                )
            }
            else -> {
                val username = path.removePrefix("/").substringBefore("/")

                HttpRequest(
                    url = INFO_BASE_URL.buildFullURL(
                        path = "api/v1/users/web_profile_info/",
                        queryParams = mapOf("username" to username)
                    ),
                    headers = API_HEADERS
                )
            }
        }

        return client.fetchJson(request)
    }

    companion object {
        const val BASE_URL: String = "https://instagram.com"
        const val INFO_BASE_URL: String = "https://i.instagram.com"
        const val APP_ID: String = "936619743392459"
        private const val PROFILE_BASE_URL = "https://www.instagram.com"

        // browsers get an empty login-walled shell; crawlers get the og tags (name, counters, avatar)
        private val CRAWLER_HEADERS = mapOf(
            "User-Agent" to "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)",
            "Accept-Language" to "en-US,en;q=0.9",
        )
        private val API_HEADERS = mapOf(
            "x-ig-app-id" to APP_ID,
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            "Accept" to "*/*",
            "Accept-Language" to "en-US,en;q=0.9",
            "Sec-Fetch-Dest" to "empty",
            "Sec-Fetch-Mode" to "cors",
            "Sec-Fetch-Site" to "same-site",
            "Referer" to "https://www.instagram.com/",
        )
    }
}