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
package ru.sokomishalov.skraper.provider.habr

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import java.time.Instant

class HabrParserTest {

    @Test
    fun `parsePosts maps hub list in page order`() {
        val posts = HabrParser.parsePosts(fixture("habr/kotlin-hub-articles.html"))

        assertEquals(4, posts.size)
        val first = posts.first()
        assertEquals("1118468", first.id)
        assertEquals("https://habr.com/ru/articles/1118468/", first.url)
        assertTrue(first.text!!.startsWith("От Android до ОС Аврора"), first.text)
        assertTrue(first.text!!.contains("\n"), "text is title + lead")
        assertEquals(Instant.parse("2026-12-10T13:29:27Z"), first.publishedAt)
        assertEquals(242, first.statistics.views)
        assertEquals(2, first.statistics.likes)
        assertEquals(0, first.statistics.comments)
        assertEquals("avicorpvladimir", first.author?.nick)
        assertEquals("https://habr.com/ru/users/avicorpvladimir/", first.author?.url)
        assertEquals(listOf("1118468", "1118456", "1117250", "1109342"), posts.map { it.id })
        assertTrue(first.media.first() is Image)
        assertEquals("https://habrastorage.org/r/w780/extt/fd/f2/06/fdf2061c2bb9d1bb37477f6304b7a5d0.jpg", first.media.first().url)
    }

    @Test
    fun `parsePosts maps user list`() {
        val posts = HabrParser.parsePosts(fixture("habr/aio350-articles.html"))

        assertEquals(4, posts.size)
        assertEquals("1116864", posts.first().id)
        assertEquals(791, posts.first().statistics.views)
        assertEquals(1, posts.first().statistics.comments)
        assertEquals(9504, posts.last().statistics.views)
        assertEquals(71, posts.last().statistics.likes)
        assertEquals("aio350", posts.first().author?.nick)
    }

    @Test
    fun `parsePosts returns empty for page without state`() {
        assertTrue(HabrParser.parsePosts("<html></html>").isEmpty())
    }

    @Test
    fun `parsePagesCount reads pagesCount`() {
        assertEquals(106, HabrParser.parsePagesCount(fixture("habr/kotlin-hub-articles.html")))
        assertEquals(18, HabrParser.parsePagesCount(fixture("habr/aio350-articles.html")))
        assertNull(HabrParser.parsePagesCount("<html></html>"))
    }

    @Test
    fun `compact view counts are parsed`() {
        val html = """<script>window.__PINIA_STATE__={"articlesList":{"articlesList":{"1":{"id":"1","timePublished":"2026-01-01T00:00:00+00:00","titleHtml":"T","statistics":{"readingCount":"28K","score":3,"commentsCount":2},"leadData":{}}},"articlesIds":{"X":["1"]},"pagesCount":1}}</script>"""

        assertEquals(28_000, HabrParser.parsePosts(html).single().statistics.views)
    }

    @Test
    fun `parseUserInfo maps card`() {
        val info = HabrParser.parseUserInfo(fixture("habr/aio350-card.json"))

        assertNotNull(info)
        assertEquals("aio350", info.nick)
        assertEquals("Igor Agapov", info.name)
        assertEquals("Web Developer", info.description)
        assertEquals(1060, info.statistics?.followers)
        assertEquals(346, info.statistics?.posts)
        assertEquals("https://habrastorage.org/getpro/habr/avatars/4d3/879/a5a/4d3879a5a72249d5267d1f152ac59d40.jpg", info.avatar?.url)
        assertEquals("https://habr.com/ru/users/aio350/", info.url)
    }

    @Test
    fun `parseHubInfo maps profile`() {
        val info = HabrParser.parseHubInfo(fixture("habr/kotlin-profile.json"))

        assertNotNull(info)
        assertEquals("kotlin", info.nick)
        assertEquals("Kotlin", info.name)
        assertEquals(17200, info.statistics?.followers)
        assertEquals(1975, info.statistics?.posts)
        assertTrue(info.avatar!!.url.startsWith("https://habrastorage.org/"))
        assertEquals("https://habr.com/ru/hubs/kotlin/", info.url)
    }

    @Test
    fun `parseTarget recognizes hub and user paths`() {
        assertEquals(HabrParser.Target(HabrParser.Kind.HUB, "kotlin"), HabrParser.parseTarget("/ru/hubs/kotlin/articles/"))
        assertEquals(HabrParser.Target(HabrParser.Kind.HUB, "kotlin"), HabrParser.parseTarget("https://habr.com/ru/hubs/kotlin/articles/page3/"))
        assertEquals(HabrParser.Target(HabrParser.Kind.USER, "aio350"), HabrParser.parseTarget("/ru/users/aio350/publications/articles/"))
        assertEquals(HabrParser.Target(HabrParser.Kind.USER, "aio350"), HabrParser.parseTarget("/ru/users/aio350/articles/"))
        assertNull(HabrParser.parseTarget("/ru/articles/1118468/"))
    }

    @Test
    fun `supports habr but leaves rss feeds to RssSkraper`() {
        val skraper = HabrSkraper()
        assertTrue(skraper.supports("https://habr.com/ru/hubs/kotlin/articles/"))
        assertTrue(skraper.supports("https://habr.com/ru/users/aio350/articles/"))
        assertFalse(skraper.supports("https://habr.com/ru/rss/hubs/kotlin/articles/?fl=ru"))
        assertFalse(skraper.supports("https://habr.com/ru/rss/users/aio350/publications/articles/"))
        assertFalse(skraper.supports("https://habr.com/ru/rss"))
        assertFalse(skraper.supports("https://example.com/ru/hubs/kotlin/articles/"))
    }
}
