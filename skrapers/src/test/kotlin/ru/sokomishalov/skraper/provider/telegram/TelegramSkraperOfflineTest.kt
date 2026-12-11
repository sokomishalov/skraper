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
package ru.sokomishalov.skraper.provider.telegram

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture

class TelegramSkraperOfflineTest {

    /** Answers every page with the same channel html (posts 563..584); fails instead of looping forever. */
    private class FakeClient(private val body: String) : SkraperClient {
        val requests = mutableListOf<String>()

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request.url
            check(requests.size <= MAX_REQUESTS) { "pagination did not terminate: $requests" }
            return HttpResponse(body = body.toByteArray())
        }
    }

    @Test
    fun `stops at the start of the channel and emits the cursor post`() = runBlocking {
        val client = FakeClient(fixture("telegram/durov-channel.html"))

        val posts = TelegramSkraper(client).getPosts("/durov").toList()

        // first page: 584..572 (the oldest, 563, is the cursor); cursor page: only 563 is <= cursor and nothing is older
        assertEquals(listOf("https://t.me/s/durov", "https://t.me/s/durov/563"), client.requests)
        assertEquals(20, posts.size)
        assertEquals(posts.size, posts.map { it.id }.distinct().size)
        assertEquals("/durov/584", posts.first().id)
        assertEquals("/durov/563", posts.last().id)
    }

    @Test
    fun `an empty page ends the feed`() = runBlocking {
        val client = FakeClient("<html><body><main></main></body></html>")

        val posts = TelegramSkraper(client).getPosts("/durov").toList()

        assertEquals(0, posts.size)
        assertEquals(1, client.requests.size)
    }

    private companion object {
        const val MAX_REQUESTS = 10
    }
}
