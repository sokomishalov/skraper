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
package ru.sokomishalov.skraper.provider.mastodon

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.UrlSkraper
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.hostMatches
import ru.sokomishalov.skraper.internal.string.escapeUrl
import ru.sokomishalov.skraper.internal.string.unescapeUrl
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.buildFullURL
import ru.sokomishalov.skraper.provider.rss.isFeedUrl
import java.io.IOException
import java.net.URL
import java.time.Duration

/**
 * Mastodon-compatible servers (any instance) through the public REST API, anonymously.
 *
 * Domain-less provider: [supports] is shape-based (`/@user`, `/users/user`, `/tags/tag`); feed urls of the same shape
 * (`/@user.rss`, `/tags/tag.rss` ...) are rejected so they reach the RSS reader. User timelines exclude replies and reblogs.
 * It is registered second-to-last in [Skrapers.providers], so [Skrapers.findSuitable] asks every host-specific
 * provider (tiktok.com/@, youtube.com/@, threads.com/@ ...) first; that order is what keeps them winning.
 * [HOSTS_OF_OTHER_PROVIDERS] is only a small safety net for hosts with the same path shape when this skraper is used standalone.
 *
 * The host is verified on first use through `/api/v1/instance` (cached per host for [INSTANCE_TTL]);
 * a host that does not answer like a Mastodon server fails with [IllegalArgumentException].
 * Only a 404 or a 2xx that is not an instance document means "not Mastodon" ([IllegalArgumentException]); other statuses and IO errors surface as [java.io.IOException] / the IO cause.
 * Only successful checks are cached: a failure is rethrown and the next call probes the host again.
 *
 * @param baseUrl server used by the path-based [getPosts] / [getPageInfo]
 */
open class MastodonSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client,
    private val baseUrl: String = "https://mastodon.social"
) : UrlSkraper {

    private val verifiedHosts = ExpiringCache<String, Boolean>(ttl = INSTANCE_TTL)

    override fun getPosts(path: String): Flow<Post> = getPostsByUrl(absolute(path))

    override suspend fun getPageInfo(path: String): PageInfo? = getPageInfoByUrl(absolute(path))

    override fun getPostsByUrl(url: String): Flow<Post> = flow {
        val target = Target.parse(url) ?: return@flow
        verify(target.origin)
        val accountId = when (target.kind) {
            Kind.USER -> lookup(target)?.let { MastodonParser.parseAccountId(it) } ?: return@flow
            Kind.TAG -> null
        }
        val endpoint = when (target.kind) {
            Kind.USER -> "/api/v1/accounts/$accountId/statuses"
            Kind.TAG -> "/api/v1/timelines/tag/${target.value.unescapeUrl().escapeUrl()}"
        }
        val params = when (target.kind) {
            Kind.USER -> mapOf("exclude_replies" to "true", "exclude_reblogs" to "true")
            Kind.TAG -> emptyMap()
        }

        var maxId: String? = null
        do {
            val pageUrl = target.origin.buildFullURL(path = endpoint, queryParams = params + mapOf("limit" to PAGE_SIZE, "max_id" to maxId))
            val json = client.fetchString(HttpRequest(url = pageUrl)) ?: break
            emitBatch(MastodonParser.parsePosts(json)) { this }
            // a page may hold only reblogs (skipped), so paginate on the last raw id, not on emitted posts
            val next = MastodonParser.parseLastId(json)
            maxId = next?.takeIf { it != maxId }
        } while (maxId != null)
    }

    override suspend fun getPageInfoByUrl(url: String): PageInfo? {
        val target = Target.parse(url)?.takeIf { it.kind == Kind.USER } ?: return null
        verify(target.origin)
        return lookup(target)?.let { MastodonParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        val host = parsed.host.lowercase()
        if (parsed.protocol !in setOf("http", "https") || host.isBlank()) return false
        if (host.hostMatches(*HOSTS_OF_OTHER_PROVIDERS)) return false
        val path = parsed.path.orEmpty()
        // feeds (`/@user.rss`, `/tags/tag.rss`, `/users/user/feed` ...) are left to RssSkraper, registered right after this one;
        // a plain profile or hashtag literally named like a feed (`/tags/rss`, `/users/feed`) stays here
        if (url.isFeedUrl() && !PLAIN_PATH.matches(path)) return false
        return SUPPORTED_PATH.containsMatchIn(path)
    }

    override suspend fun resolve(media: Media): Media = media

    private suspend fun lookup(target: Target): String? {
        val url = target.origin.buildFullURL(path = "/api/v1/accounts/lookup", queryParams = mapOf("acct" to target.value))
        return client.fetchString(HttpRequest(url = url))
    }

    private suspend fun verify(origin: String) {
        val host = URL(origin).host
        verifiedHosts.getOrPut(origin) {
            // IO errors and cancellation propagate as they are; only a 404 or a non-instance 2xx body means "not Mastodon"
            val response = client.request(HttpRequest(url = "$origin/api/v1/instance"))
            when (response.status) {
                404 -> throw IllegalArgumentException(notMastodon(host))
                !in 200..299 -> throw IOException("Mastodon instance check failed for $host: HTTP ${response.status}")
            }
            val body = response.body?.toString(Charsets.UTF_8)
            require(body != null && MastodonParser.isInstance(body)) { notMastodon(host) }
            true
        }
    }

    private fun notMastodon(host: String) = "$host is not a Mastodon-compatible server"

    private fun absolute(path: String): String = if (path.startsWith("http")) path else baseUrl.trimEnd('/') + "/" + path.trimStart('/')

    private enum class Kind { USER, TAG }

    private class Target(val origin: String, val kind: Kind, val value: String) {
        companion object {
            fun parse(url: String): Target? {
                val parsed = runCatching { URL(url) }.getOrNull() ?: return null
                val segments = parsed.path.orEmpty().split('/').filter { it.isNotBlank() }
                val first = segments.firstOrNull() ?: return null
                val (kind, value) = when {
                    first.startsWith("@") && first.length > 1 -> Kind.USER to first.removePrefix("@")
                    first == "users" && segments.size > 1 -> Kind.USER to segments[1]
                    first == "tags" && segments.size > 1 -> Kind.TAG to segments[1]
                    else -> return null
                }
                val port = if (parsed.port != -1) ":${parsed.port}" else ""
                return Target(origin = "${parsed.protocol}://${parsed.host}$port", kind = kind, value = value)
            }
        }
    }

    private companion object {
        val INSTANCE_TTL: Duration = Duration.ofHours(1)
        const val PAGE_SIZE: Int = 40
        val SUPPORTED_PATH = Regex("^/@[^/]+/?$|^/users/[^/]+/?$|^/tags/[^/]+/?$")
        val PLAIN_PATH = Regex("^/(?:@|users/|tags/)[^/.]+/?$")
        val HOSTS_OF_OTHER_PROVIDERS = arrayOf("tiktok.com", "youtube.com", "medium.com", "threads.com", "threads.net", "substack.com")
    }
}
