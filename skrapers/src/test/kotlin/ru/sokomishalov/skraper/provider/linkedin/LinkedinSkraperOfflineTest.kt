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
package ru.sokomishalov.skraper.provider.linkedin

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture
import java.io.IOException

/**
 * Offline tests of [LinkedinSkraper]: auth wall handling and error propagation.
 */
class LinkedinSkraperOfflineTest {

    private class FakeClient(private val handler: (HttpRequest) -> HttpResponse) : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = handler(request)
    }

    @Test
    fun `auth wall status 999 means no data`() = runBlocking {
        val skraper = LinkedinSkraper(client = FakeClient { HttpResponse(status = 999, body = "<html>Sign in</html>".toByteArray()) })

        assertTrue(skraper.getCompanyPosts("microsoft").toList().isEmpty())
        assertNull(skraper.getCompanyInfo("microsoft"))
        assertTrue(skraper.getUserArticles("williamhgates").toList().isEmpty())
        assertNull(skraper.getUserInfo("williamhgates"))
    }

    @Test
    fun `login redirect page without json-ld means no data`() = runBlocking {
        val skraper = LinkedinSkraper(client = FakeClient { HttpResponse(body = "<html><body>Sign in to LinkedIn</body></html>".toByteArray()) })

        assertTrue(skraper.getCompanyPosts("microsoft").toList().isEmpty())
        assertNull(skraper.getCompanyInfo("microsoft"))
    }

    @Test
    fun `sends html accept header and parses a page`() = runBlocking {
        var accept: String? = null
        val skraper = LinkedinSkraper(client = FakeClient {
            accept = it.headers["Accept"]
            HttpResponse(body = fixture("linkedin/microsoft-company.html").toByteArray())
        })

        assertEquals(3, skraper.getCompanyPosts("microsoft").toList().size)
        assertTrue(accept!!.startsWith("text/html"), accept)
    }

    @Test
    fun `io failures propagate`() {
        val skraper = LinkedinSkraper(client = FakeClient { throw IOException("boom") })

        assertThrows(IOException::class.java) { runBlocking { skraper.getCompanyInfo("microsoft") } }
        assertThrows(IOException::class.java) { runBlocking { skraper.getCompanyPosts("microsoft").toList() } }
    }
}
