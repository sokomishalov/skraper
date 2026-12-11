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

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture

class VkSkraperOfflineTest {

    private val client = object : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = when {
            request.url.startsWith("https://vk.com/") ->
                HttpResponse(headers = mapOf("content-type" to "text/html; charset=utf-8"), body = fixture("vk/mdk-community.html").toByteArray())
            else -> HttpResponse(status = 500, body = """{"error":{"error_code":15}}""".toByteArray())
        }
    }

    @Test
    fun `first page is still emitted when pagination breaks`() = runBlocking {
        val posts = VkSkraper(client).getCommunityPosts("mdk").toList()

        assertEquals(10, posts.size)
        assertTrue(posts.first().text.orEmpty().startsWith("Псс, парень!"))
    }
}
