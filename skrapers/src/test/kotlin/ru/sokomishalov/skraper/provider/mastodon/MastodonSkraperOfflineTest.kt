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
package ru.sokomishalov.skraper.provider.mastodon

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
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

/**
 * Offline tests of [MastodonSkraper]: url shapes, host verification and its caching, pagination.
 */
class MastodonSkraperOfflineTest {

    private class FakeClient(private val handler: (String) -> HttpResponse) : SkraperClient {
        val urls = mutableListOf<String>()
        override suspend fun request(request: HttpRequest): HttpResponse = handler(request.url).also { urls += request.url }
    }

    private fun json(body: String) = HttpResponse(body = body.toByteArray())

    @Test
    fun `supports matches mastodon url shapes`() {
        val skraper = MastodonSkraper(client = FakeClient { HttpResponse(404) })

        assertTrue(skraper.supports("https://mastodon.social/@Gargron"))
        assertTrue(skraper.supports("https://fosstodon.org/@kotlin/"))
        assertTrue(skraper.supports("https://mastodon.social/users/Gargron"))
        assertTrue(skraper.supports("https://mastodon.social/tags/kotlin"))
        assertFalse(skraper.supports("https://mastodon.social/@Gargron/117759386030032696"))
        assertFalse(skraper.supports("https://mastodon.social/"))
        assertFalse(skraper.supports("https://example.com/about"))
        assertFalse(skraper.supports("not a url"))
    }

    @Test
    fun `supports rejects hosts of specific providers when used standalone`() {
        val skraper = MastodonSkraper(client = FakeClient { HttpResponse(404) })

        assertFalse(skraper.supports("https://www.tiktok.com/@nasa"))
        assertFalse(skraper.supports("https://www.youtube.com/@MrBeast"))
        assertFalse(skraper.supports("https://medium.com/@someone"))
        assertFalse(skraper.supports("https://www.threads.com/@zuck"))
        assertFalse(skraper.supports("https://www.threads.net/@zuck"))
        assertFalse(skraper.supports("https://someone.substack.com/@x"))
    }

    @Test
    fun `non mastodon host fails with a clear message and is not cached`() = runBlocking {
        val client = FakeClient { HttpResponse(404) }
        val skraper = MastodonSkraper(client = client)

        repeat(2) {
            val error = assertThrows(IllegalArgumentException::class.java) {
                runBlocking { skraper.getPostsByUrl("https://example.com/@user").toList() }
            }
            assertEquals("example.com is not a Mastodon-compatible server", error.message)
        }
        assertEquals(2, client.urls.count { it == "https://example.com/api/v1/instance" })
        assertFalse(client.urls.any { it.contains("/accounts/") })
    }

    @Test
    fun `instance check distinguishes not mastodon from transient failures`() {
        fun check(response: HttpResponse): Throwable? {
            val client = FakeClient { response }
            return runCatching { runBlocking { MastodonSkraper(client = client).getPostsByUrl("https://x.example/@u").toList() } }.exceptionOrNull()
        }

        val forbidden = check(HttpResponse(403))
        assertTrue(forbidden is java.io.IOException, forbidden.toString())
        assertEquals("Mastodon instance check failed for x.example: HTTP 403", forbidden?.message)
        assertTrue(check(HttpResponse(429)) is java.io.IOException)
        assertTrue(check(HttpResponse(503)) is java.io.IOException)
        assertTrue(check(HttpResponse(404)) is IllegalArgumentException)
        assertTrue(check(json("<html>hi</html>")) is IllegalArgumentException)
    }

    @Test
    fun `tag segment is url encoded`() = runBlocking {
        val client = FakeClient { url ->
            when {
                url.endsWith("/api/v1/instance") -> json(fixture("mastodon/instance.json"))
                else -> json("[]")
            }
        }
        MastodonSkraper(client = client).getPostsByUrl("https://h.example/tags/a b").toList()
        assertTrue(client.urls.any { it.contains("/timelines/tag/a+b") || it.contains("/timelines/tag/a%20b") }, client.urls.toString())
    }

    @Test
    fun `instance check is cached per host and posts paginate by max_id`() = runBlocking {
        val statuses = fixture("mastodon/statuses.json")
        val client = FakeClient { url ->
            when {
                url.endsWith("/api/v1/instance") -> json(fixture("mastodon/instance.json"))
                url.contains("/accounts/lookup") -> json(fixture("mastodon/lookup.json"))
                url.contains("max_id=117759037814634007") -> json("[]")
                url.contains("/accounts/1/statuses") -> json(statuses)
                else -> HttpResponse(404)
            }
        }
        val skraper = MastodonSkraper(client = client)

        val first = skraper.getPostsByUrl("https://mastodon.social/@Gargron").toList()
        val second = skraper.getPostsByUrl("https://mastodon.social/@Gargron").toList()

        assertEquals(1, first.size)
        assertEquals(1, second.size)
        assertEquals(1, client.urls.count { it.endsWith("/api/v1/instance") })
        assertTrue(client.urls.any { it.contains("acct=Gargron") })
        assertTrue(client.urls.any { it.contains("exclude_reblogs=true") })
        assertEquals(2, client.urls.count { it.contains("max_id=117759037814634007") })
    }

    @Test
    fun `tag url reads the tag timeline of the url host and page info reads the lookup`() = runBlocking {
        val client = FakeClient { url ->
            when {
                url.endsWith("/api/v1/instance") -> json(fixture("mastodon/instance.json"))
                url.contains("/timelines/tag/kotlin") && url.contains("max_id") -> json("[]")
                url.contains("/timelines/tag/kotlin") -> json(fixture("mastodon/tag.json"))
                url.contains("/accounts/lookup") -> json(fixture("mastodon/lookup.json"))
                else -> HttpResponse(404)
            }
        }
        val skraper = MastodonSkraper(client = client, baseUrl = "https://other.example")

        assertEquals(5, skraper.getPostsByUrl("https://fosstodon.org/tags/kotlin").toList().size)
        assertEquals("Gargron", skraper.getPageInfoByUrl("https://fosstodon.org/@Gargron")?.nick)
        assertTrue(client.urls.all { it.startsWith("https://fosstodon.org/") })
    }

    @Test
    fun `path based api uses baseUrl`() = runBlocking {
        val client = FakeClient { url ->
            when {
                url.endsWith("/api/v1/instance") -> json(fixture("mastodon/instance.json"))
                url.contains("/accounts/lookup") -> json(fixture("mastodon/lookup.json"))
                else -> HttpResponse(404)
            }
        }
        val skraper = MastodonSkraper(client = client, baseUrl = "https://my.example")

        assertEquals("Gargron", skraper.getPageInfo("/@Gargron")?.nick)
        assertTrue(client.urls.all { it.startsWith("https://my.example/") })
    }
}
