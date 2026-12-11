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
package ru.sokomishalov.skraper.provider.weibo

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.toList
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture
import java.io.IOException

/**
 * Offline proof of the visitor-cookie lifecycle: the cookies are fetched at runtime, cached,
 * and re-fetched exactly once when the API answers `ok != 1`.
 */
class WeiboSkraperOfflineTest {

    private class FakeClient(private val okAfterVisitors: Int) : SkraperClient {
        val visitorCalls = mutableListOf<HttpRequest>()
        val indexCalls = mutableListOf<HttpRequest>()

        override suspend fun request(request: HttpRequest): HttpResponse {
            return if ("genvisitor2" in request.url) {
                visitorCalls += request
                val n = visitorCalls.size
                HttpResponse(
                    body = """visitor_gray_callback({"retcode":20000000,"data":{"sub":"sub$n","subp":"subp$n"}});""".toByteArray(),
                    cookies = mapOf("SUB" to "SUB$n", "SUBP" to "SUBP$n")
                )
            } else {
                indexCalls += request
                val cookie = request.headers["Cookie"].orEmpty()
                val ok = visitorCalls.size >= okAfterVisitors && cookie.contains("SUB=SUB${visitorCalls.size}")
                val body = if (ok) fixture("weibo/get-index.json") else """{"ok":-100,"url":"https://passport.weibo.com/sso/signin"}"""
                HttpResponse(body = body.toByteArray())
            }
        }
    }

    @Test
    fun `refetches visitor cookies once when the first getIndex answers not ok`() = runBlocking {
        val client = FakeClient(okAfterVisitors = 2)

        val posts = WeiboSkraper(client).getUserPosts("1669879400").toList()

        assertEquals(10, posts.size)
        assertEquals(2, client.visitorCalls.size)
        assertEquals(2, client.indexCalls.size)
        assertTrue(client.indexCalls.last().headers.getValue("Cookie").contains("SUB=SUB2"))
        assertTrue(client.indexCalls.last().headers.getValue("Cookie").contains("SUBP=SUBP2"))
        assertEquals("https://m.weibo.cn/u/1669879400", client.indexCalls.last().headers["Referer"])
        assertEquals("1", client.indexCalls.last().headers["MWeibo-Pwa"])
        assertEquals("XMLHttpRequest", client.indexCalls.last().headers["X-Requested-With"])
    }

    @Test
    fun `caches visitor cookies across calls`() = runBlocking {
        val client = FakeClient(okAfterVisitors = 1)
        val skraper = WeiboSkraper(client)

        skraper.getUserPosts("1669879400").toList()
        skraper.getUserPosts("1669879400").toList()

        assertEquals(1, client.visitorCalls.size)
    }

    @Test
    fun `throws a clear error after one retry when the api keeps answering not ok`() = runBlocking {
        val client = FakeClient(okAfterVisitors = 99)

        val e = assertThrows<IOException> { WeiboSkraper(client).getUserPosts("1669879400").toList() }

        assertEquals("Weibo API still refuses after visitor-cookie refresh (ok=-100)", e.message)
        assertEquals(2, client.visitorCalls.size)
        assertEquals(2, client.indexCalls.size)
    }
}
