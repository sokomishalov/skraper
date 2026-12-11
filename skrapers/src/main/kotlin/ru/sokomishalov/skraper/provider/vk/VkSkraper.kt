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
package ru.sokomishalov.skraper.provider.vk

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.cache.withRetryOnStale
import ru.sokomishalov.skraper.internal.consts.WIN_1251_ENCODING
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByClass
import ru.sokomishalov.skraper.internal.jsoup.getFirstElementByTag
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.internal.serialization.getString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.*
import java.net.URLEncoder
import java.nio.charset.Charset
import java.time.Duration

/**
 * VK community walls, scraped anonymously.
 *
 * The community HTML embeds an `apiPrefetchCache` blob with the first `wall.get` page and the `groups.getById` info;
 * both are parsed by [VkParser]. Further pages are loaded from `api.vk.com/method/wall.get` with an anonymous token
 * (`login.vk.com/?act=get_anonym_token`, the same one the web client requests for logged-out visitors), cached for
 * [TOKEN_TTL] and re-issued once if a call fails.
 *
 * Personal walls are not available without authorization: their pages prefetch only profile data, so [getPosts]
 * emits nothing for them while [getPageInfo] still works.
 *
 * @author sokomishalov
 */
open class VkSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val first = fetchPageHtml(path)?.let { VkParser.parseWallPage(it) } ?: return@flow
        emitBatch(first.posts) { this }

        val ownerId = first.ownerId ?: return@flow
        var cursor = first.nextFrom
        while (cursor != null) {
            // pagination is best effort: when the anonymous token path breaks, keep what was already emitted
            val page = try {
                fetchWallPage(ownerId = ownerId, startFrom = cursor)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                break
            }
            if (page.posts.isEmpty()) break
            emitBatch(page.posts) { this }
            cursor = page.nextFrom
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return fetchPageHtml(path)?.let { VkParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        return arrayOf("vk.com", "vk.ru").any { it in url.host }
    }

    override suspend fun resolve(media: Media): Media {
        return when (media) {
            is Video -> {
                val page = client.fetchDocument(HttpRequest(url = media.url, headers = PAGE_HEADERS))
                val video = page?.getFirstElementByTag("video")
                media.copy(
                    url = video
                        ?.getElementsByTag("source")
                        ?.lastOrNull()
                        ?.attr("src")
                        ?: media.url,
                    thumbnail = video
                        ?.attr("poster")
                        ?.toImage()
                        ?: media.thumbnail
                )
            }
            is Image -> {
                val page = client.fetchDocument(HttpRequest(url = media.url, headers = PAGE_HEADERS))
                val url = page
                    ?.getFirstElementByClass("PhotoviewPage__photo")
                    ?.getFirstElementByTag("img")
                    ?.attr("src")

                media.copy(url = url ?: media.url)
            }
            else -> media
        }
    }

    private suspend fun fetchPageHtml(path: String): String? {
        val response = client.request(HttpRequest(url = BASE_URL.buildFullURL(path = path), headers = PAGE_HEADERS))
        val charset = response.headers.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value
            ?.substringAfter("charset=", "")
            ?.substringBefore(";")
            ?.trim()
            ?.trim('"')
            ?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: WIN_1251_ENCODING
        return response.body?.toString(charset)
    }

    private suspend fun fetchWallPage(ownerId: String, startFrom: String): VkWallPage {
        return TOKENS.withRetryOnStale(TOKEN_KEY, loader = { fetchAnonymousToken() }) { token ->
            val url = "$API_URL/method/wall.get?v=$API_VERSION&owner_id=$ownerId&count=$API_PAGE_SIZE&start_from=$startFrom" +
                    "&access_token=${URLEncoder.encode(token, "UTF-8")}"
            val response = client.request(HttpRequest(url = url, headers = API_HEADERS)).body.readJsonNodes()?.get("response")
                ?: error("VK wall.get failed for $ownerId from $startFrom")
            VkParser.parseWallResponse(response, ownerId)
        }
    }

    private suspend fun fetchAnonymousToken(): String {
        val body = "client_id=$WEB_APP_ID&token_type=messages&client_secret=$WEB_APP_SECRET&version=1&app_id=$WEB_APP_ID"
        val response = client.request(
            HttpRequest(
                url = "$LOGIN_URL/?act=get_anonym_token",
                method = POST,
                headers = API_HEADERS + ("Content-Type" to "application/x-www-form-urlencoded"),
                body = body.toByteArray(),
            )
        )
        return response.body.readJsonNodes()?.getString("data.access_token") ?: error("VK anonymous token request failed")
    }

    companion object {
        const val BASE_URL = "https://vk.com"

        private const val API_URL = "https://api.vk.com"
        private const val LOGIN_URL = "https://login.vk.com"
        private const val API_VERSION = "5.199"
        private const val API_PAGE_SIZE = 100

        // VK's public web-client identifiers: static per client release and not user credentials (unlike runtime-rotating
        // values such as doc_ids). If VK changes them, the anonymous token request fails and [getPosts] degrades to the first page only.
        private const val WEB_APP_ID = "6287487"
        private const val WEB_APP_SECRET = "QbYic1K3lEV5kTGiqlq2"

        private const val USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
        private val PAGE_HEADERS = mapOf("User-Agent" to USER_AGENT, "Accept" to "text/html", "Accept-Language" to "en-US")
        private val API_HEADERS = mapOf("User-Agent" to USER_AGENT, "Origin" to BASE_URL)

        private const val TOKEN_KEY = "anonymous"
        private val TOKEN_TTL = Duration.ofHours(6)
        private val TOKENS = ExpiringCache<String, String>(ttl = TOKEN_TTL)
    }
}
