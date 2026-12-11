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
package ru.sokomishalov.skraper.provider.hackernews

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.UrlSkraper
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.buildFullURL
import ru.sokomishalov.skraper.provider.rss.isFeedUrl

/**
 * Hacker News: lists through the Algolia HN Search API (page pagination), user info through the Firebase API.
 * Paths: `/news`, `/newest`, `/ask`, `/show`, `/submitted?id=<user>` for posts and `/user?id=<user>` for the page info.
 * It is a [UrlSkraper] because the user name lives in the url query.
 *
 * @author sokomishalov
 */
open class HackerNewsSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : UrlSkraper {

    override fun getPosts(path: String): Flow<Post> = getPostsByUrl(absolute(path))

    override suspend fun getPageInfo(path: String): PageInfo? = getPageInfoByUrl(absolute(path))

    override fun getPostsByUrl(url: String): Flow<Post> = flow {
        val query = HackerNewsParser.parseListQuery(url) ?: return@flow
        var page = 0
        do {
            val requestUrl = ALGOLIA_API_URL.buildFullURL(
                path = query.endpoint,
                queryParams = mapOf("tags" to query.tags, "hitsPerPage" to PAGE_SIZE, "page" to page)
            )
            val json = client.fetchString(HttpRequest(url = requestUrl)) ?: break
            val posts = HackerNewsParser.parsePosts(json)
            emitBatch(posts) { this }
            page++
        } while (posts.isNotEmpty() && page < (HackerNewsParser.parseTotalPages(json) ?: 0))
    }

    override suspend fun getPageInfoByUrl(url: String): PageInfo? {
        val id = HackerNewsParser.parseUserId(url) ?: return null
        val json = client.fetchString(HttpRequest(url = FIREBASE_API_URL.buildFullURL(path = "user/$id.json"))) ?: return null
        return HackerNewsParser.parsePageInfo(json)
    }

    override fun supports(url: String): Boolean {
        // the front page feed (news.ycombinator.com/rss) is left to RssSkraper
        return url.urlHostMatches("news.ycombinator.com") && !url.isFeedUrl()
    }

    override suspend fun resolve(media: Media): Media = media

    private fun absolute(path: String): String = if (path.startsWith("http")) path else HackerNewsParser.WEB_URL + "/" + path.trimStart('/')

    companion object {
        private const val ALGOLIA_API_URL: String = "https://hn.algolia.com/api/v1"
        private const val FIREBASE_API_URL: String = "https://hacker-news.firebaseio.com/v0"
        private const val PAGE_SIZE: Int = 30
    }
}
