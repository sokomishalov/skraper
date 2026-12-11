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
package ru.sokomishalov.skraper.cli

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Author
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.UnknownMedia
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.model.Post
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArgsTest {

    @Test
    fun `url target resolves to url mode`() {
        val target = resolveTarget("https://news.ycombinator.com/news")
        assertEquals(Target.ByUrl("https://news.ycombinator.com/news"), target)
    }

    @Test
    fun `provider name with path resolves to provider mode`() {
        val target = resolveTarget("reddit", "r/memes")
        assertIs<Target.ByProvider>(target)
        assertEquals("reddit", target.skraper.provider)
        assertEquals("r/memes", target.path)
    }

    @Test
    fun `bad targets are rejected`() {
        assertFailsWith<IllegalArgumentException> { resolveTarget("nosuchprovider", "x") }
        assertFailsWith<IllegalArgumentException> { resolveTarget("reddit") }
        assertFailsWith<IllegalArgumentException> { resolveTarget("https://news.ycombinator.com/news", "extra") }
    }

    @Test
    fun `parseSince accepts date, local date time and instant`() {
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), parseSince("2026-12-01"))
        assertEquals(Instant.parse("2026-12-01T10:15:30Z"), parseSince("2026-12-01T10:15:30"))
        assertEquals(Instant.parse("2026-12-01T10:15:30Z"), parseSince("2026-12-01T12:15:30+02:00"))
        assertEquals(Instant.parse("2026-12-01T10:15:30Z"), parseSince("2026-12-01T10:15:30Z"))
        assertFailsWith<IllegalArgumentException> { parseSince("yesterday") }
    }

    @Test
    fun `takeSince stops at first older post and lets undated posts pass`() = runBlocking {
        val since = Instant.parse("2026-12-01T00:00:00Z")
        val posts = listOf(
            Post(id = "new", publishedAt = Instant.parse("2026-12-05T00:00:00Z")),
            Post(id = "undated", publishedAt = null),
            Post(id = "edge", publishedAt = since),
            Post(id = "old", publishedAt = Instant.parse("2026-11-30T23:59:59Z")),
            Post(id = "after-old", publishedAt = Instant.parse("2026-12-06T00:00:00Z")),
        )
        assertEquals(listOf("new", "undated", "edge"), flowOf(*posts.toTypedArray()).takeSince(since).toList().map { it.id })
        assertEquals(posts.size, flowOf(*posts.toTypedArray()).takeSince(null).toList().size)
    }

    @Test
    fun `json output contains url and author`() {
        val json = Serialization.JSON.run { listOf(Post(id = "1", url = "https://example.com/p/1", author = Author(nick = "bob"))).serialize() }
        assertTrue(json.contains("\"url\" : \"https://example.com/p/1\""), json)
        assertTrue(json.contains("\"author\""), json)
        assertTrue(json.contains("\"bob\""), json)
    }

    @Test
    fun `parseProxy and timeout validate input without echoing password`() {
        val ex = assertFailsWith<IllegalArgumentException> { parseProxyOption("ftp://user:s3cret@host:1") }
        assertTrue(!ex.message.orEmpty().contains("s3cret"), ex.message)
        assertEquals("host", parseProxyOption("http://u:p@host:8080")?.host)
        assertNull(parseProxyOption(null))
        assertFailsWith<IllegalArgumentException> { parseTimeout("0") }
        assertFailsWith<IllegalArgumentException> { parseTimeout("abc") }
        assertEquals(java.time.Duration.ofSeconds(15), parseTimeout("15"))
    }

    @Test
    fun `buildClientConfig combines proxy and timeout`() {
        val config = buildClientConfig("http://u:p@127.0.0.1:3128", "7")
        assertEquals(ru.sokomishalov.skraper.client.ProxyType.HTTP, config.proxy?.type)
        assertEquals("u", config.proxy?.username)
        assertEquals(ru.sokomishalov.skraper.client.ProxyType.SOCKS, buildClientConfig("socks5://127.0.0.1:1080", null).proxy?.type)
        assertEquals(java.time.Duration.ofSeconds(7), config.connectTimeout)
        assertEquals(java.time.Duration.ofSeconds(7), config.readTimeout)
        assertEquals(ru.sokomishalov.skraper.client.SkraperClientConfig(), buildClientConfig(null, null))
    }

    @Test
    fun `media carry a type discriminator in json and yaml`() {
        val posts = listOf(Post(id = "1", media = listOf(Image("https://cdn/i.jpg"), Video("https://cdn/v.mp4"), Audio("https://cdn/a.mp3"), UnknownMedia("https://cdn/x"))))

        val json = Serialization.JSON.run { posts.serialize() }
        val types = com.fasterxml.jackson.databind.ObjectMapper().readTree(json)[0]["media"].map { it["type"]?.asText() }
        assertEquals(listOf("image", "video", "audio", "unknown"), types, json)

        val yaml = Serialization.YAML.run { posts.serialize() }
        assertTrue(yaml.contains("type: \"image\"") || yaml.contains("type: image"), yaml)
    }

    @Test
    fun `json output writes instants as iso strings`() {
        val json = Serialization.JSON.run { listOf(Post(id = "1", publishedAt = Instant.parse("2026-12-01T10:00:00Z"))).serialize() }
        assertTrue(json.contains("\"2026-12-01T10:00:00Z\""), json)
    }
}
