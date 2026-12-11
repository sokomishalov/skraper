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
package ru.sokomishalov.skraper.mcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.model.Post
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SkraperToolsTest {

    private val mapper = ObjectMapper()

    private fun ToolOutput.json(): JsonNode {
        assertFalse(isError, "unexpected error result: $text")
        return mapper.readTree(text)
    }

    @Test
    fun `ktor client is not on the classpath so Skrapers auto-detects OkHttp`() {
        assertFailsWith<ClassNotFoundException> { Class.forName("io.ktor.client.HttpClient") }
        assertTrue(Skrapers.available().isNotEmpty())
    }

    @Test
    fun `list_providers names every provider`() {
        val names = SkraperTools.listProviders().json().map { it["name"].asText() }
        assertEquals(Skrapers.available().size, names.size)
        assertTrue("hackernews" in names, names.toString())
        assertTrue("youtube" in names, names.toString())
    }

    @Test
    fun `get_posts returns at most limit posts as a JSON array`() = runBlocking {
        val posts = SkraperTools.getPosts("https://news.ycombinator.com/submitted?id=pg", limit = 3).json()
        assertTrue(posts.isArray)
        assertTrue(posts.size() in 1..3, "got ${posts.size()} posts")
        assertTrue(posts[0]["id"].asText().isNotBlank())
        assertTrue(posts[0]["publishedAt"].isTextual, "dates are ISO strings: ${posts[0]}")
    }

    @Test
    fun `get_posts with unknown url is an error result`() = runBlocking {
        val result = SkraperTools.getPosts("https://example.invalid/whatever")
        assertTrue(result.isError)
        assertEquals("No provider supports https://example.invalid/whatever", result.text)
    }

    @Test
    fun `get_page_info with unknown url is an error result`() = runBlocking {
        val result = SkraperTools.getPageInfo("https://example.invalid/whatever")
        assertTrue(result.isError)
        assertEquals("No provider supports https://example.invalid/whatever", result.text)
    }

    @Test
    fun `get_posts rejects an invalid since`() = runBlocking {
        val result = SkraperTools.getPosts("https://news.ycombinator.com/submitted?id=pg", since = "yesterday")
        assertTrue(result.isError)
        assertTrue("since" in result.text, result.text)
    }

    @Test
    fun `limit is clamped to 1 to 100`() {
        assertEquals(1, clampLimit(0))
        assertEquals(1, clampLimit(-5))
        assertEquals(20, clampLimit(20))
        assertEquals(100, clampLimit(1000))
    }

    @Test
    fun `since accepts dates and instants`() {
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), parseSince("2026-12-01"))
        assertEquals(Instant.parse("2026-12-01T10:15:30Z"), parseSince("2026-12-01T10:15:30Z"))
        assertEquals(Instant.parse("2026-12-01T08:15:30Z"), parseSince("2026-12-01T10:15:30+02:00"))
        assertFailsWith<IllegalArgumentException> { parseSince("last week") }
    }

    @Test
    fun `takeSince stops at the first older post and lets undated posts pass`() = runBlocking {
        val since = Instant.parse("2026-12-01T00:00:00Z")
        val posts = flowOf(
            Post(id = "new", publishedAt = Instant.parse("2026-12-05T00:00:00Z")),
            Post(id = "undated"),
            Post(id = "old", publishedAt = Instant.parse("2026-11-01T00:00:00Z")),
            Post(id = "new-after-old", publishedAt = Instant.parse("2026-12-06T00:00:00Z")),
        )
        assertEquals(listOf("new", "undated"), posts.takeSince(since).toList().map { it.id })
        assertEquals(4, posts.takeSince(null).toList().size)
    }

    @Test
    fun `resolve_media rejects an unknown type`() = runBlocking {
        val result = SkraperTools.resolveMedia("https://www.youtube.com/watch?v=dQw4w9WgXcQ", type = "gif")
        assertTrue(result.isError)
        assertTrue("image, video, audio" in result.text, result.text)
    }

    @Test
    fun `resolve_media keeps a direct media url and reports its type`() = runBlocking {
        val media = SkraperTools.resolveMedia("https://example.com/a/picture.jpg", type = "image").json()
        assertEquals("image", media["type"].asText())
        assertEquals("https://example.com/a/picture.jpg", media["url"].asText())
    }

    @Test
    fun `download_media refuses blank and relative dirs`() = runBlocking {
        val blank = SkraperTools.downloadMedia("https://example.com/a.jpg", dir = " ")
        assertTrue(blank.isError)
        assertTrue("absolute" in blank.text, blank.text)

        val relative = SkraperTools.downloadMedia("https://example.com/a.jpg", dir = "some/relative/dir")
        assertTrue(relative.isError)
        assertTrue("absolute" in relative.text, relative.text)
        assertFalse(File("some").exists())
    }

    @Test
    fun `download_media creates the dir and returns the saved file path`() = runBlocking {
        val dir = Files.createTempDirectory("skraper-mcp").toFile().resolve("nested/dir")
        try {
            val result = SkraperTools.downloadMedia("https://news.ycombinator.com/y18.svg", dir = dir.absolutePath, type = "image")
            assertFalse(result.isError, result.text)
            val saved = File(result.json()["path"].asText())
            assertTrue(saved.isFile && saved.length() > 0, "saved file: $saved")
            assertEquals(dir.absolutePath, saved.parentFile.absolutePath)
        } finally {
            dir.parentFile.parentFile.deleteRecursively()
        }
    }

    @Test
    fun `client config is read from env`() {
        val config = clientConfigFromEnv(mapOf("SKRAPER_PROXY" to "socks5://user:secret@127.0.0.1:1080", "SKRAPER_TIMEOUT_SECONDS" to "7"))
        assertEquals(ProxyType.SOCKS, config.proxy?.type)
        assertEquals("secret", config.proxy?.password)
        assertEquals(Duration.ofSeconds(7), config.connectTimeout)
        assertEquals(Duration.ofSeconds(7), config.readTimeout)

        val defaults = clientConfigFromEnv(emptyMap())
        assertNull(defaults.proxy)
    }

    @Test
    fun `invalid env config fails without leaking the proxy password`() {
        val proxy = assertFailsWith<IllegalArgumentException> { clientConfigFromEnv(mapOf("SKRAPER_PROXY" to "ftp://user:secret@host:21")) }
        assertTrue("SKRAPER_PROXY" in proxy.message.orEmpty())
        assertFalse("secret" in proxy.message.orEmpty())

        val timeout = assertFailsWith<IllegalArgumentException> { clientConfigFromEnv(mapOf("SKRAPER_TIMEOUT_SECONDS" to "0")) }
        assertTrue("SKRAPER_TIMEOUT_SECONDS" in timeout.message.orEmpty())
    }
}
