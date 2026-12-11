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
import kotlinx.coroutines.withTimeout
import kotlinx.io.Buffer
import kotlinx.io.readString
import kotlinx.io.writeString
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
            assertEquals(dir.canonicalPath, saved.parentFile.path)
            assertEquals("${mediaFileName("https://news.ycombinator.com/y18.svg")}.svg", saved.name)

            // the same url again never overwrites the first file
            saved.writeText("keep me")
            val second = File(SkraperTools.downloadMedia("https://news.ycombinator.com/y18.svg", dir = dir.absolutePath, type = "image").json()["path"].asText())
            assertEquals("${mediaFileName("https://news.ycombinator.com/y18.svg")}_1.svg", second.name)
            assertEquals("keep me", saved.readText())
        } finally {
            dir.parentFile.parentFile.deleteRecursively()
        }
    }

    @Test
    fun `media file names are unique per url and keep the last path segment`() {
        val a = mediaFileName("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        val b = mediaFileName("https://www.youtube.com/watch?v=jNQXAC9IVRw")
        assertTrue(Regex("watch-[0-9a-f]{8}").matches(a), a)
        assertTrue(Regex("watch-[0-9a-f]{8}").matches(b), b)
        assertTrue(a != b, "query-only difference must change the name: $a")
        assertEquals(a, mediaFileName("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))

        assertTrue(Regex("picture-[0-9a-f]{8}").matches(mediaFileName("https://cdn.example.com/img/picture.jpg?w=100")))
        assertTrue(Regex("media-[0-9a-f]{8}").matches(mediaFileName("https://example.com/")))
    }

    @Test
    fun `media file names cannot traverse out of the dir`() {
        listOf(
            "https://example.com/..%2F..%2F..%2Fetc%2Fpasswd",
            "https://example.com/a/../../..",
            "https://example.com/%2e%2e",
            "https://example.com/x/..\\..\\evil.sh",
            "../../etc/passwd",
        ).forEach { url ->
            val name = mediaFileName(url)
            assertTrue(Regex("[A-Za-z0-9_-]+-[0-9a-f]{8}").matches(name), "$url -> $name")
            assertFalse(name.startsWith(".") || name.startsWith("-"), "$url -> $name")
        }
    }

    @Test
    fun `reserved file names skip existing files and running downloads`() {
        val dir = Files.createTempDirectory("skraper-mcp-names").toFile().canonicalFile
        try {
            File(dir, "clip-0000abcd.mp4").writeText("x")
            assertEquals("clip-0000abcd_1", SkraperTools.reserveFileName(dir, "clip-0000abcd"))
            // still reserved (download running): the next call picks another name
            assertEquals("clip-0000abcd_2", SkraperTools.reserveFileName(dir, "clip-0000abcd"))
            assertEquals("fresh-0000abcd", SkraperTools.reserveFileName(dir, "fresh-0000abcd"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `serve returns on immediate EOF`() = runBlocking {
        withTimeout(10_000) { serve(buildServer(), Buffer(), Buffer()) }
    }

    @Test
    fun `serve answers initialize then returns on EOF`() = runBlocking {
        val input = Buffer().apply {
            writeString("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"t","version":"0"}}}""" + "\n")
        }
        val output = Buffer()
        withTimeout(10_000) { serve(buildServer(), input, output) }
        val response = output.readString()
        assertTrue("\"serverInfo\"" in response, response)
    }

    @Test
    fun `client config is read from env`() {
        val config = clientConfigFromEnv(mapOf("SKRAPER_PROXY" to "http://user:secret@127.0.0.1:3128", "SKRAPER_TIMEOUT_SECONDS" to "7"))
        assertEquals(ProxyType.HTTP, config.proxy?.type)
        assertEquals("secret", config.proxy?.password)
        assertEquals(ProxyType.SOCKS, clientConfigFromEnv(mapOf("SKRAPER_PROXY" to "socks5://127.0.0.1:1080")).proxy?.type)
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

    @Test
    fun `authenticated SOCKS proxy is refused at startup without leaking the password`() {
        val e = assertFailsWith<IllegalArgumentException> { configureFromEnv(mapOf("SKRAPER_PROXY" to "socks5://user:secret@127.0.0.1:1080")) }
        assertEquals("Invalid SKRAPER_PROXY: SOCKS proxy authentication is not supported by OkHttpSkraperClient", e.message)
        assertFalse("secret" in e.message.orEmpty())
    }
}
