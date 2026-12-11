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
package ru.sokomishalov.skraper.provider.habr

import kotlinx.coroutines.flow.Flow
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post

/**
 * @author sokomishalov
 */

fun HabrSkraper.getHubPosts(hub: String): Flow<Post> {
    return getPosts(path = "/ru/hubs/$hub/articles/")
}

fun HabrSkraper.getUserPosts(login: String): Flow<Post> {
    return getPosts(path = "/ru/users/$login/articles/")
}

suspend fun HabrSkraper.getHubInfo(hub: String): PageInfo? {
    return getPageInfo(path = "/ru/hubs/$hub/articles/")
}

suspend fun HabrSkraper.getUserInfo(login: String): PageInfo? {
    return getPageInfo(path = "/ru/users/$login/articles/")
}
