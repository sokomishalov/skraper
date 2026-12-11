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

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.UrlSkraper
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.host
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.buildFullURL

/**
 * Substack: the publication archive API (cursor pagination), the RSS channel for publication info
 * and the public profile API for user info. Anonymous; paywalled posts are emitted as the API returns them
 * (title, subtitle, cover), nothing is circumvented.
 *
 * It is a [UrlSkraper] because publications may live on custom domains.
 * [supports] recognises `*.substack.com` and `substack.com/@handle` only: a custom domain cannot be told apart
 * by host, so it is not picked by [Skrapers.findSuitable]; reach it through [getPostsByUrl] or the extensions.
 *
 * @param baseUrl publication url (e.g. \`https://www.astralcodexten.com\`) the path-based [getPosts] / [getPageInfo] resolve against
 * @author sokomishalov
 */
open class SubstackSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client,
    private val baseUrl: String = ""
) : UrlSkraper {

    override fun getPosts(path: String): Flow<Post> = getPostsByUrl(absolute(path))

    override suspend fun getPageInfo(path: String): PageInfo? = getPageInfoByUrl(absolute(path))

    override fun getPostsByUrl(url: String): Flow<Post> = flow {
        val base = resolvePublicationUrl(url) ?: return@flow
        var cursor: String? = null
        val seen = mutableSetOf<String>()
        do {
            val requestUrl = base.buildFullURL(
                path = "/api/v1/archive",
                queryParams = mapOf("sort" to "new", "limit" to PAGE_SIZE, "cursor" to cursor)
            )
            val json = client.fetchString(HttpRequest(url = requestUrl)) ?: break
            val posts = SubstackParser.parseArchive(json)
            emitBatch(posts) { this }
            cursor = SubstackParser.parseNextCursor(json)
        } while (posts.isNotEmpty() && cursor != null && seen.add(cursor))
    }

    override suspend fun getPageInfoByUrl(url: String): PageInfo? {
        val handle = SubstackParser.parseHandle(url)
        if (handle != null) {
            val json = client.fetchString(HttpRequest(url = profileApiUrl(handle))) ?: return null
            return SubstackParser.parseUserInfo(json)
        }
        val xml = client.fetchString(HttpRequest(url = SubstackParser.origin(url) + "/feed")) ?: return null
        return SubstackParser.parsePublicationInfo(xml)
    }

    override fun supports(url: String): Boolean {
        val host = runCatching { url.host }.getOrNull()?.removePrefix("www.") ?: return false
        return host.endsWith(".substack.com") || SubstackParser.parseHandle(url) != null
    }

    override suspend fun resolve(media: Media): Media = media

    /** Origin of a publication url; a `substack.com/@handle` url is mapped to the handle's primary publication. */
    private suspend fun resolvePublicationUrl(url: String): String? {
        val handle = SubstackParser.parseHandle(url) ?: return SubstackParser.origin(url)
        val json = client.fetchString(HttpRequest(url = profileApiUrl(handle))) ?: return null
        return SubstackParser.parsePrimaryPublicationUrl(json)
    }

    private fun profileApiUrl(handle: String): String = "${SubstackParser.WEB_URL}/api/v1/user/$handle/public_profile"

    /** Full urls stay as is, \`@handle\` maps to the profile, other paths resolve against [baseUrl] (else a publication name). */
    internal fun absolute(path: String): String = when {
        "://" in path -> path
        path.startsWith("@") -> SubstackParser.profileUrl(path.drop(1))
        baseUrl.isNotBlank() -> baseUrl.trimEnd('/') + "/" + path.trimStart('/')
        else -> SubstackParser.publicationUrl(path)
    }

    companion object {
        private const val PAGE_SIZE: Int = 25
    }
}
