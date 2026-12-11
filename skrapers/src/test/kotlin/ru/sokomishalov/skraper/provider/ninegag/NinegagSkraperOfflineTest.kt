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
package ru.sokomishalov.skraper.provider.ninegag

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture

class NinegagSkraperOfflineTest {

    /** Answers every page with [body]; fails instead of looping forever. */
    private class FakeClient(private val body: String) : SkraperClient {
        val requests = mutableListOf<String>()

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request.url
            check(requests.size <= MAX_REQUESTS) { "pagination did not terminate: $requests" }
            return HttpResponse(body = body.toByteArray())
        }
    }

    @Test
    fun `stops when the page has no next cursor`() = runBlocking {
        val page = fixture("ninegag/synthetic-section.html").replace("after=aQ1LGEq%2Ca9RxgGZ&c=2", "")
        val client = FakeClient(page)

        val posts = NinegagSkraper(client).getPosts("/funny").toList()

        assertEquals(2, posts.size)
        assertEquals(1, client.requests.size)
    }

    @Test
    fun `stops on a repeated next cursor`() = runBlocking {
        val client = FakeClient(fixture("ninegag/synthetic-section.html"))

        val posts = NinegagSkraper(client).getPosts("/funny").toList()

        assertEquals(4, posts.size)
        assertEquals(2, client.requests.size)
        assertTrue(client.requests[1].endsWith("/funny?after=aQ1LGEq%2Ca9RxgGZ&c=2"), client.requests[1])
    }

    private companion object {
        const val MAX_REQUESTS = 10
    }
}
