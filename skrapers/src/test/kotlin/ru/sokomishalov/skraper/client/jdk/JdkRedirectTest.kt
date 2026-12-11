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

package ru.sokomishalov.skraper.client.jdk

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClientConfig
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals

class JdkRedirectTest {

    private class Seen(val method: String, val path: String, val cookie: String?, val body: String)

    private lateinit var server: HttpServer
    private val seen = CopyOnWriteArrayList<Seen>()
    private val base get() = "http://127.0.0.1:${server.address.port}"

    @BeforeEach
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            seen += Seen(ex.requestMethod, ex.requestURI.path, ex.requestHeaders.getFirst("Cookie"), ex.requestBody.readBytes().decodeToString())
            when (ex.requestURI.path) {
                "/start" -> {
                    ex.responseHeaders.add("Location", "next/target") // relative
                    ex.responseHeaders.add("Set-Cookie", "s=1; Path=/")
                    ex.sendResponseHeaders(302, -1)
                }
                "/missing" -> {
                    val bytes = "not here".toByteArray()
                    ex.sendResponseHeaders(404, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
                "/empty-error" -> ex.sendResponseHeaders(503, -1)
                "/post-redirect" -> {
                    ex.responseHeaders.add("Location", "/next/target")
                    ex.sendResponseHeaders(303, -1)
                }
                else -> {
                    val bytes = "done".toByteArray()
                    ex.sendResponseHeaders(200, bytes.size.toLong())
                    ex.responseBody.use { it.write(bytes) }
                }
            }
            ex.close()
        }
        server.start()
    }

    @AfterEach
    fun stop() = server.stop(0)

    @Test
    fun `Relative Location is followed and cookies are merged with user cookie`() = runBlocking {
        val resp = JdkSkraperClient().request(HttpRequest("$base/start", headers = mapOf("cookie" to "u=9")))

        assertEquals(200, resp.status)
        assertEquals("done", resp.body!!.decodeToString())
        assertEquals(listOf("/start", "/next/target"), seen.map { it.path })
        assertEquals("u=9", seen[0].cookie)
        assertEquals("u=9; s=1", seen[1].cookie)
    }

    @Test
    fun `Redirect is not followed when disabled`() = runBlocking {
        val resp = JdkSkraperClient(SkraperClientConfig(followRedirects = false)).request(HttpRequest("$base/start"))

        assertEquals(302, resp.status)
        assertEquals(listOf("/start"), seen.map { it.path })
    }

    @Test
    fun `POST becomes bodyless GET on 303`() = runBlocking {
        val resp = JdkSkraperClient().request(HttpRequest("$base/post-redirect", method = POST, body = "payload".toByteArray()))

        assertEquals(200, resp.status)
        assertEquals(listOf("POST" to "payload", "GET" to ""), seen.map { it.method to it.body })
    }

    @Test
    fun `Error status is returned with its body instead of throwing`() = runBlocking {
        val notFound = JdkSkraperClient().request(HttpRequest("$base/missing"))
        assertEquals(404, notFound.status)
        assertEquals("not here", notFound.body!!.decodeToString())

        val unavailable = JdkSkraperClient().request(HttpRequest("$base/empty-error"))
        assertEquals(503, unavailable.status)
        assertEquals(0, unavailable.body?.size ?: 0)
    }
}
