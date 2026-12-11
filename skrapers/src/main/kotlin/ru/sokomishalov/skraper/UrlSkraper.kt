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
package ru.sokomishalov.skraper

import kotlinx.coroutines.flow.Flow
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post

/**
 * Optional extension of [Skraper] for providers whose host is not fixed (Mastodon instances, RSS feeds, Substack publications...).
 *
 * [Skrapers.getPosts] and [Skrapers.getPageInfo] pass the full url (scheme, host, path and query) to these methods
 * instead of calling [Skraper.getPosts] / [Skraper.getPageInfo] with the url path only.
 */
interface UrlSkraper : Skraper {

    /**
     * @param url full posts url
     * @return flow of posts
     */
    fun getPostsByUrl(url: String): Flow<Post>

    /**
     * @param url full page url
     * @return page info
     */
    suspend fun getPageInfoByUrl(url: String): PageInfo?
}
