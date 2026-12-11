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
@file:Suppress("BlockingMethodInNonBlockingContext")

package ru.sokomishalov.skraper.client

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.internal.serialization.getString
import java.io.IOException
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.text.Charsets.UTF_8

@Execution(ExecutionMode.CONCURRENT)
abstract class SkraperClientTck {

    protected abstract val client: SkraperClient

    protected abstract fun clientWith(config: SkraperClientConfig): SkraperClient

    @Test
    fun `Fetch byte array`() = runBlocking {
        val resp = client.request(HttpRequest("https://www.wikipedia.org/"))

        assertNotNull(resp)
        assertEquals(200, resp.status)
        assertTrue { resp.headers.isNotEmpty() }
        assertNotNull(resp.body)
        assertTrue { resp.body!!.isNotEmpty() }
    }

    @Test
    fun `Redirect to https`() = runBlocking {
        val resp = client.request(HttpRequest("http://github.com/"))

        assertNotNull(resp)
        assertEquals(200, resp.status)
        assertNotNull(resp.body)
        assertTrue { resp.body!!.isNotEmpty() }
    }

    @Test
    fun `Fetch document`() = runBlocking {
        val document = client.fetchDocument(HttpRequest("https://google.com"))

        assertNotNull(document)
        assertTrue { document.body().hasParent() }
    }

    @Test
    fun `Fetch complex json`() = runBlocking {
        val echoJson = client.fetchJson(HttpRequest(
            url = "https://postman-echo.com/post",
            method = POST,
            headers = mapOf(
                "foo" to "bar",
                "Content-Type" to "application/json"
            ),
            body = """{"bar": "foo"}""".toByteArray(UTF_8)
        ))

        assertNotNull(echoJson)
        assertEquals("bar", echoJson.getString("headers.foo"))
        assertEquals("foo", echoJson.getString("data.bar"))
    }

    @Test
    fun `Bad url`() = runBlocking<Unit> {
        assertFails {
            client.fetchBytes(HttpRequest("https://very-badurl.badurl"))
        }
    }

    @Test
    fun `File download`() = runBlocking {
        val tempFile = Files.createTempFile("test-pfx", ".bin").toFile().apply { deleteOnExit() }

        assertTrue { tempFile.exists() }
        assertEquals(0L, tempFile.length())

        client.download(HttpRequest("https://www.wikipedia.org/portal/wikipedia.org/assets/img/Wikipedia-logo-v2.png"), tempFile)

        assertTrue { tempFile.exists() }
        assertTrue("Downloaded file should not be empty") { tempFile.length() > 0 }
    }

    @Test
    fun `Cookies are parsed`() = runBlocking {
        val resp = client.request(HttpRequest("https://httpbin.org/response-headers?Set-Cookie=a%3D1&Set-Cookie=b%3D2"))

        assertEquals(mapOf("a" to "1", "b" to "2"), resp.cookies)
    }

    @Test
    fun `Download fails on 404`() = runBlocking<Unit> {
        val tmp = Files.createTempFile("test-404", ".bin").toFile().apply { deleteOnExit() }

        assertFailsWith<IOException> { client.download(HttpRequest("https://httpbin.org/status/404"), tmp) }
        assertTrue { !tmp.exists() || tmp.length() == 0L }
    }

    @Test
    fun `Unreachable proxy is used`() = runBlocking<Unit> {
        val proxied = clientWith(SkraperClientConfig(proxy = ProxyConfig(host = "127.0.0.1", port = 1)))

        val error = assertFails { proxied.request(HttpRequest("https://example.com")) }

        // the connection to the proxy (port 1) is refused, not a response from example.com
        assertTrue("Expected an IO failure, got $error") { generateSequence<Throwable>(error) { it.cause }.any { it is IOException } }
    }
}
