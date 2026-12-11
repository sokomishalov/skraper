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
package ru.sokomishalov.skraper.provider.vimeo

import kotlinx.coroutines.flow.Flow
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post


/**
 * @author sokomishalov
 */

fun VimeoSkraper.getUserPosts(username: String): Flow<Post> {
    return getPosts(path = "/${username}")
}

fun VimeoSkraper.getChannelPosts(channel: String): Flow<Post> {
    return getPosts(path = "/channels/${channel}")
}

/**
 * Always returns an empty flow: the anonymous Vimeo category API is gone. Use [getChannelPosts] instead.
 */
@Deprecated("Vimeo categories are no longer available anonymously; always empty.", ReplaceWith("getChannelPosts(category)"))
fun VimeoSkraper.getCategoryPosts(category: String, subCategory: String? = null): Flow<Post> {
    return getPosts(path = "/categories/$category/videos${subCategory?.let { "?subcategory=$it" }.orEmpty()}")
}

suspend fun VimeoSkraper.getUserInfo(username: String): PageInfo? {
    return getPageInfo(path = "/${username}")
}