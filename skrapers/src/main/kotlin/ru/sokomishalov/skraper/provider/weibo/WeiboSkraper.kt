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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.cache.withRetryOnStale
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import java.io.IOException
import java.time.Duration

/**
 * Weibo through the mobile site container API (`m.weibo.cn/api/container/getIndex`), anonymously.
 *
 * The API needs the `SUB`/`SUBP` visitor cookies that Weibo itself hands to every anonymous visitor
 * (`genvisitor2`). They are obtained at runtime, cached for [VISITOR_TTL] and re-fetched once when the API
 * answers `ok != 1` (login redirect). If it still does, [IOException] is thrown (a refusal on a later page
 * only ends the flow, posts already emitted stay valid).
 *
 * Paths: `/u/<uid>` (or a bare uid / any weibo url holding it). Pagination follows `cardlistInfo.since_id`;
 * the anonymous first page usually carries none, so in practice only the first page (10 posts) is available.
 * Long posts (`isLongText`) are returned truncated as the timeline shows them.
 *
 * @author sokomishalov
 */
open class WeiboSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    private val visitorCookies = ExpiringCache<String, String>(ttl = VISITOR_TTL)

    override fun getPosts(path: String): Flow<Post> = flow {
        val uid = WeiboParser.parseUid(path) ?: return@flow
        var sinceId: String? = null
        val seen = mutableSetOf<String>()
        do {
            val json = getIndex(uid, containerId = "107603$uid", sinceId = sinceId, failOnRefusal = sinceId == null) ?: break
            emitBatch(WeiboParser.parsePosts(json)) { this }
            sinceId = WeiboParser.parseNextSinceId(json)?.takeIf { seen.add(it) }
        } while (sinceId != null)
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val uid = WeiboParser.parseUid(path) ?: return null
        return getIndex(uid)?.let(WeiboParser::parsePageInfo)
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull() ?: return false
        return host == "weibo.com" || host.endsWith(".weibo.com") || host == "weibo.cn" || host.endsWith(".weibo.cn")
    }

    override suspend fun resolve(media: Media): Media = media

    /** Raw getIndex JSON; after one visitor-cookie refresh a persistent refusal throws [IOException], or yields null when [failOnRefusal] is false. */
    private suspend fun getIndex(uid: String, containerId: String? = null, sinceId: String? = null, failOnRefusal: Boolean = true): String? {
        val query = buildList {
            add("type=uid")
            add("value=$uid")
            containerId?.let { add("containerid=$it") }
            sinceId?.let { add("since_id=$it") }
        }.joinToString("&")
        val request = HttpRequest(
            url = "https://m.weibo.cn/api/container/getIndex?$query",
            headers = HEADERS + ("Referer" to "https://m.weibo.cn/u/$uid"),
        )
        return try {
            visitorCookies.withRetryOnStale(COOKIES_KEY, ::loadVisitorCookies) { cookies ->
                val body = client.request(request.copy(headers = request.headers + ("Cookie" to cookies))).body?.toString(Charsets.UTF_8)
                if (body == null || !WeiboParser.isOk(body)) throw StaleVisitorException(WeiboParser.okValue(body))
                body
            }
        } catch (e: StaleVisitorException) {
            if (failOnRefusal) throw IOException("Weibo API still refuses after visitor-cookie refresh (ok=${e.ok})") else null
        }
    }

    private suspend fun loadVisitorCookies(): String {
        val response = client.request(
            HttpRequest(
                url = VISITOR_URL,
                method = POST,
                headers = HEADERS + mapOf(
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "Referer" to "https://visitor.passport.weibo.cn/visitor/visitor",
                ),
                body = "cb=visitor_gray_callback&ver=20250916&request_id=&tid=&from=weibo".toByteArray(),
            )
        )
        val cookies = response.cookies.filterKeys { it == "SUB" || it == "SUBP" }.takeIf { it.size == 2 }
            ?: response.body?.toString(Charsets.UTF_8)?.let(WeiboParser::parseVisitorCookies)
            ?: throw IOException("Weibo did not grant visitor cookies (HTTP ${response.status})")
        return cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private class StaleVisitorException(val ok: String?) : IOException("Weibo rejected the visitor cookies (ok=$ok)")

    private companion object {
        const val COOKIES_KEY = "visitor"
        const val VISITOR_URL = "https://visitor.passport.weibo.cn/visitor/genvisitor2"
        val VISITOR_TTL: Duration = Duration.ofHours(6)
        val HEADERS = mapOf(
            "User-Agent" to "Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1",
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "zh-CN,zh;q=0.9,en;q=0.8",
            "MWeibo-Pwa" to "1",
            "X-Requested-With" to "XMLHttpRequest",
        )
    }
}
