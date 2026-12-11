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

import org.junit.jupiter.api.Test
import java.net.InetSocketAddress
import java.net.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkraperClientConfigTest {

    @Test
    fun `parse http with auth`() {
        assertEquals(ProxyConfig(ProxyType.HTTP, "1.2.3.4", 8080, "u", "p"), ProxyConfig.parse("http://u:p@1.2.3.4:8080"))
    }

    @Test
    fun `parse socks5`() {
        assertEquals(ProxyType.SOCKS, ProxyConfig.parse("socks5://h:1080").type)
    }

    @Test
    fun `parse https maps to HTTP`() {
        assertEquals(ProxyType.HTTP, ProxyConfig.parse("https://h:443").type)
    }

    @Test
    fun `parse rejects missing port`() {
        assertFailsWith<IllegalArgumentException> { ProxyConfig.parse("http://h") }
    }

    @Test
    fun `url-encoded password decoded`() {
        assertEquals("p@ss", ProxyConfig.parse("http://u:p%40ss@h:1").password)
    }

    @Test
    fun `toJavaProxy maps type and address`() {
        val proxy = ProxyConfig.parse("socks://h:1080").toJavaProxy()
        assertEquals(Proxy.Type.SOCKS, proxy.type())
        assertEquals(InetSocketAddress.createUnresolved("h", 1080), proxy.address())
    }

    @Test
    fun `toString masks password`() {
        assertFalse("secret" in ProxyConfig.parse("http://u:secret@h:1").toString())
    }

    @Test
    fun `invalid proxy url errors never echo the password`() {
        listOf("http://user:s3cr et@host:8080", "http://user:s3cr%et@host:8080", "http://user:s3cret%@host:8080", "http://user:s3cret@ho st:8080").forEach { url ->
            val e = assertFailsWith<IllegalArgumentException>(url) { ProxyConfig.parse(url) }
            val message = e.message.orEmpty()
            assertTrue(message.startsWith("Invalid proxy url"), message)
            assertFalse("s3cr" in message, message)
            assertNull(e.cause, url)
        }
    }
}
