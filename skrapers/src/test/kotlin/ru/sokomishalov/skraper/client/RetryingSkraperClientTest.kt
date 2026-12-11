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

package ru.sokomishalov.skraper.client

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.io.IOException
import java.time.Duration

class RetryingSkraperClientTest {

    private class FakeClient(private val handler: (Int) -> HttpResponse) : SkraperClient {
        var calls = 0
        override suspend fun request(request: HttpRequest): HttpResponse = handler(++calls)
    }

    private class FakeDownloadClient(private val handler: (Int) -> Unit) : SkraperClient {
        var calls = 0
        override suspend fun request(request: HttpRequest): HttpResponse = HttpResponse()
        override suspend fun download(request: HttpRequest, destFile: File) = handler(++calls)
    }

    private val req = HttpRequest("http://example.invalid/")
    private val fast = Duration.ofMillis(1)

    @Test
    fun `retries 503 then succeeds`() = runBlocking {
        val fake = FakeClient { n -> HttpResponse(if (n == 1) 503 else 200) }
        val response = RetryingSkraperClient(fake, initialBackoff = fast).request(req)
        assertEquals(200, response.status)
        assertEquals(2, fake.calls)
    }

    @Test
    fun `gives up after maxAttempts`() = runBlocking {
        val fake = FakeClient { HttpResponse(503) }
        val response = RetryingSkraperClient(fake, maxAttempts = 3, initialBackoff = fast).request(req)
        assertEquals(503, response.status)
        assertEquals(3, fake.calls)
    }

    @Test
    fun `does not retry 404`() = runBlocking {
        val fake = FakeClient { HttpResponse(404) }
        val response = RetryingSkraperClient(fake, initialBackoff = fast).request(req)
        assertEquals(404, response.status)
        assertEquals(1, fake.calls)
    }

    @Test
    fun `retries IOException`() = runBlocking {
        val fake = FakeClient { n -> if (n == 1) throw IOException("boom") else HttpResponse(200) }
        val response = RetryingSkraperClient(fake, initialBackoff = fast).request(req)
        assertEquals(200, response.status)
        assertEquals(2, fake.calls)
    }

    @Test
    fun `rethrows IOException after maxAttempts`() {
        val fake = FakeClient { throw IOException("boom") }
        assertThrows(IOException::class.java) {
            runBlocking { RetryingSkraperClient(fake, maxAttempts = 2, initialBackoff = fast).request(req) }
        }
        assertEquals(2, fake.calls)
    }

    @Test
    fun `does not retry CancellationException`() {
        val fake = FakeClient { throw CancellationException("cancelled") }
        assertThrows(CancellationException::class.java) {
            runBlocking { RetryingSkraperClient(fake, initialBackoff = fast).request(req) }
        }
        assertEquals(1, fake.calls)
    }

    @Test
    fun `honors Retry-After`() = runBlocking {
        val fake = FakeClient { n -> if (n == 1) HttpResponse(429, mapOf("retry-after" to "0")) else HttpResponse(200) }
        val started = System.nanoTime()
        // backoff would be 10s: finishing quickly proves Retry-After (case-insensitive) was used
        val response = RetryingSkraperClient(fake, initialBackoff = Duration.ofSeconds(10)).request(req)
        assertEquals(200, response.status)
        assertEquals(2, fake.calls)
        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(5))
    }

    @Test
    fun `backoff is capped at 30 seconds`() {
        val client = RetryingSkraperClient(FakeClient { HttpResponse() }, initialBackoff = Duration.ofSeconds(10))
        assertEquals(10_000L, client.backoff(1, null))
        assertEquals(20_000L, client.backoff(2, null))
        assertEquals(30_000L, client.backoff(3, null))
        assertEquals(30_000L, client.backoff(30, null))
        assertEquals(30_000L, client.backoff(1, mapOf("Retry-After" to "3600")))
    }

    @Test
    fun `non numeric Retry-After falls back to backoff`() = runBlocking {
        val fake = FakeClient { n -> if (n == 1) HttpResponse(503, mapOf("Retry-After" to "Wed, 21 Oct 2026 07:28:00 GMT")) else HttpResponse(200) }
        val response = RetryingSkraperClient(fake, initialBackoff = fast).request(req)
        assertEquals(200, response.status)
        assertEquals(2, fake.calls)
    }

    @Test
    fun `download retries 503 HttpStatusException`() = runBlocking {
        val fake = FakeDownloadClient { n -> if (n == 1) throw HttpStatusException(503, req.url) }
        RetryingSkraperClient(fake, initialBackoff = fast).download(req, File.createTempFile("retry", ".tmp"))
        assertEquals(2, fake.calls)
    }

    @Test
    fun `download does not retry 404 HttpStatusException`() {
        val fake = FakeDownloadClient { throw HttpStatusException(404, req.url) }
        val e = assertThrows(HttpStatusException::class.java) {
            runBlocking { RetryingSkraperClient(fake, initialBackoff = fast).download(req, File.createTempFile("retry", ".tmp")) }
        }
        assertEquals(404, e.status)
        assertEquals(1, fake.calls)
    }

    @Test
    fun `download retries IOException`() = runBlocking {
        val fake = FakeDownloadClient { n -> if (n == 1) throw IOException("boom") }
        RetryingSkraperClient(fake, initialBackoff = fast).download(req, File.createTempFile("retry", ".tmp"))
        assertEquals(2, fake.calls)
    }

}
