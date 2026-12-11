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

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.jdk.JdkSkraperClient
import ru.sokomishalov.skraper.client.ktor.KtorSkraperClient
import ru.sokomishalov.skraper.client.okhttp.OkHttpSkraperClient
import ru.sokomishalov.skraper.client.spring.SpringReactiveSkraperClient
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Offline checks that every built-in client goes through the configured proxy.
 */
class SkraperClientProxyTest {

    private val clients: Map<String, (SkraperClientConfig) -> SkraperClient> = mapOf(
        "jdk" to { JdkSkraperClient(it) },
        "okhttp" to { OkHttpSkraperClient(it) },
        "ktor" to { KtorSkraperClient(it) },
        "spring" to { SpringReactiveSkraperClient(it) },
    )

    private fun basic(user: String, pass: String) = "Basic " + Base64.getEncoder().encodeToString("$user:$pass".toByteArray())

    @Test
    fun `Plain http request goes through the proxy`() {
        clients.forEach { (name, factory) ->
            FakeProxy().use { proxy ->
                val client = factory(SkraperClientConfig(proxy = ProxyConfig(host = "127.0.0.1", port = proxy.port)))
                val result = runCatching { runBlocking { client.request(HttpRequest("http://example.invalid/some/path")) } }

                val line = proxy.requests.first().requestLine
                if (name == "spring") {
                    // reactor-netty always tunnels through CONNECT, the fake answers it with 407
                    assertEquals("CONNECT example.invalid:80 HTTP/1.1", line, name)
                } else {
                    assertEquals(200, result.getOrThrow().status, name)
                    assertTrue(line.startsWith("GET http://example.invalid/some/path"), "$name: $line")
                }
                assertNull(proxy.requests.first().headers["proxy-authorization"], name)
            }
        }
    }

    @Test
    fun `Proxy credentials are sent where supported`() {
        // ktor is excluded: it refuses authenticated proxies, see below
        listOf("jdk", "okhttp", "spring").forEach { name ->
            FakeProxy(requireAuth = true).use { proxy ->
                val config = SkraperClientConfig(proxy = ProxyConfig(host = "127.0.0.1", port = proxy.port, username = "user", password = "p@ss"))
                val client = clients.getValue(name)(config)
                runCatching { runBlocking { client.request(HttpRequest("http://example.invalid/")) } }

                assertTrue(proxy.requests.any { it.headers["proxy-authorization"] == basic("user", "p@ss") }, name)
            }
        }
    }

    @Test
    fun `Proxy credentials are sent on CONNECT for https targets`() {
        // jdk is excluded: Basic over CONNECT is disabled by the JDK default (jdk.http.auth.tunneling.disabledSchemes)
        listOf("okhttp", "spring").forEach { name ->
            FakeProxy().use { proxy ->
                val config = SkraperClientConfig(proxy = ProxyConfig(host = "127.0.0.1", port = proxy.port, username = "user", password = "p@ss"))
                val client = clients.getValue(name)(config)
                runCatching { runBlocking { client.request(HttpRequest("https://example.invalid/")) } }

                val connects = proxy.requests.filter { it.requestLine.startsWith("CONNECT example.invalid:443") }
                assertTrue(connects.any { it.headers["proxy-authorization"] == basic("user", "p@ss") }, "$name: ${proxy.requests.map { it.requestLine to it.headers }}")
            }
        }
    }

    @Test
    fun `Jdk never sends proxy credentials to https origins`() {
        FakeProxy().use { proxy ->
            val config = SkraperClientConfig(proxy = ProxyConfig(host = "127.0.0.1", port = proxy.port, username = "user", password = "p"))
            runCatching { runBlocking { JdkSkraperClient(config).request(HttpRequest("https://example.invalid/")) } }

            assertTrue(proxy.requests.none { !it.requestLine.startsWith("CONNECT") && it.headers.containsKey("proxy-authorization") })
        }
    }

    @Test
    fun `Ktor refuses authenticated and SOCKS proxies`() {
        val auth = assertFailsWith<UnsupportedOperationException> {
            KtorSkraperClient(SkraperClientConfig(proxy = ProxyConfig(host = "h", port = 1, username = "u", password = "p")))
        }
        assertEquals("Authenticated proxy is not supported by KtorSkraperClient, use OkHttpSkraperClient", auth.message)

        val socks = assertFailsWith<UnsupportedOperationException> {
            KtorSkraperClient(SkraperClientConfig(proxy = ProxyConfig(type = ProxyType.SOCKS, host = "h", port = 1)))
        }
        assertEquals("SOCKS proxy is not supported by KtorSkraperClient, use OkHttpSkraperClient", socks.message)
    }

    @Test
    fun `Spring refuses SOCKS proxies`() {
        val e = assertFailsWith<UnsupportedOperationException> {
            SpringReactiveSkraperClient(SkraperClientConfig(proxy = ProxyConfig(type = ProxyType.SOCKS, host = "h", port = 1)))
        }
        assertEquals("SOCKS proxy is not supported by SpringReactiveSkraperClient, use OkHttpSkraperClient", e.message)
    }

    @Test
    fun `Jdk and OkHttp refuse SOCKS proxy credentials instead of dropping them`() {
        val config = SkraperClientConfig(proxy = ProxyConfig(type = ProxyType.SOCKS, host = "h", port = 1, username = "u", password = "secret"))

        val jdk = assertFailsWith<UnsupportedOperationException> { JdkSkraperClient(config) }
        assertEquals("SOCKS proxy authentication is not supported by JdkSkraperClient", jdk.message)
        val okhttp = assertFailsWith<UnsupportedOperationException> { OkHttpSkraperClient(config) }
        assertEquals("SOCKS proxy authentication is not supported by OkHttpSkraperClient", okhttp.message)

        // SOCKS without credentials stays supported
        JdkSkraperClient(config.copy(proxy = config.proxy!!.copy(username = null, password = null)))
        OkHttpSkraperClient(config.copy(proxy = config.proxy!!.copy(username = null, password = null)))
    }
}
