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
package ru.sokomishalov.skraper.provider.dzen

import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class DzenSkraperOfflineTest {

    private class FakeClient(private val responses: List<String>) : SkraperClient {
        val requests = mutableListOf<HttpRequest>()

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request
            val body = responses[minOf(requests.size - 1, responses.size - 1)]
            return HttpResponse(body = body.toByteArray(), cookies = mapOf("zencookie" to "z1", "yandexuid" to "y1"))
        }
    }

    @Test
    fun `supports dzen hosts only`() {
        val skraper = DzenSkraper()

        assertTrue(skraper.supports("https://dzen.ru/rbc.ru"))
        assertTrue(skraper.supports("https://www.dzen.ru/id/123"))
        assertTrue(skraper.supports("https://zen.yandex.ru/rbc.ru"))
        assertFalse(skraper.supports("https://evildzen.ru/rbc.ru"))
        assertFalse(skraper.supports("https://example.com/dzen.ru"))
    }

    @Test
    fun `follows more link sending the cookies of the first response`() = runBlocking {
        val client = FakeClient(listOf(fixture("dzen/rbc-export.json"), fixture("dzen/rbc-more.json"), """{"items":[]}"""))

        val posts = DzenSkraper(client).getPosts("/rbc.ru").toList()

        assertEquals(7, posts.size)
        assertEquals("https://dzen.ru/api/v3/launcher/export?channel_name=rbc.ru", client.requests[0].url)
        assertFalse(client.requests[0].headers.containsKey("Cookie"))
        assertTrue(client.requests[1].url.contains("channel-more?channel_name=rbc.ru"))
        assertTrue(client.requests[1].headers["Cookie"].orEmpty().contains("zencookie=z1"))
        assertTrue(client.requests[1].headers["Cookie"].orEmpty().contains("yandexuid=y1"))
    }

    @Test
    fun `stops on a repeated more link`() = runBlocking {
        // the fixture's more link is returned for every page: it must be requested only once
        val client = FakeClient(listOf(fixture("dzen/rbc-export.json")))

        val posts = DzenSkraper(client).getPosts("/rbc.ru").toList()

        assertEquals(10, posts.size)
        assertEquals(2, client.requests.size)
    }

    @Test
    fun `resolve returns media unchanged`() = runBlocking {
        val skraper = DzenSkraper(FakeClient(emptyList()))

        assertEquals(Video("https://dzen.ru/video/watch/x"), skraper.resolve(Video("https://dzen.ru/video/watch/x")))
        assertEquals(Image("https://x/y.jpg"), skraper.resolve(Image("https://x/y.jpg")))
    }

    @Test
    fun `page info reads the channel of the first page`() = runBlocking {
        val client = FakeClient(listOf(fixture("dzen/rbc-export.json")))

        val info = DzenSkraper(client).getPageInfo("/rbc.ru")

        assertEquals("РБК", info?.name)
        assertEquals(1, client.requests.size)
    }

    private class FailingClient(private val error: Exception) : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = throw error
    }

    @Test
    fun `client errors propagate instead of ending the feed silently`() {
        val skraper = DzenSkraper(FailingClient(IOException("connection reset")))

        assertThrows(IOException::class.java) { runBlocking { skraper.getPosts("/rbc.ru").toList() } }
        assertThrows(IOException::class.java) { runBlocking { skraper.getPageInfo("/rbc.ru") } }
    }

    @Test
    fun `cancellation propagates`() {
        val skraper = DzenSkraper(FailingClient(CancellationException("cancelled")))

        assertThrows(CancellationException::class.java) { runBlocking { skraper.getPosts("/rbc.ru").toList() } }
        assertThrows(CancellationException::class.java) { runBlocking { skraper.getPageInfo("/rbc.ru") } }
    }
}
