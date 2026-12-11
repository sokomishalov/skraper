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
package ru.sokomishalov.skraper.provider.rss

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import java.time.Instant

class RssParserTest {

    private val xml = fixture("rss/habr-kotlin.rss")

    @Test
    fun `parsePosts maps feed items`() {
        val posts = RssParser.parsePosts(xml)

        assertEquals(6, posts.size)
        val first = posts.first()
        assertEquals("https://habr.com/ru/articles/1118468/", first.id)
        assertTrue(first.text.orEmpty().startsWith("От Android до ОС Аврора: перенос библиотеки на Kotlin Multiplatform и создание общего UI\n\n"))
        assertTrue(first.text.orEmpty().contains("Rusmeteo"))
        assertTrue(!first.text.orEmpty().contains("<p>"))
        assertTrue(first.url.orEmpty().startsWith("https://habr.com/ru/articles/1118468/"))
        assertEquals(Instant.parse("2026-12-10T13:29:27Z"), first.publishedAt)
        assertEquals("avicorpvladimir", first.author?.name)
    }

    @Test
    fun `parsePageInfo reads channel`() {
        val info = RssParser.parsePageInfo(xml, "https://habr.com/ru/rss/hubs/kotlin/articles/?fl=ru")!!

        assertEquals("Все статьи подряд / Kotlin / Хабр", info.name)
        assertEquals("habr.com", info.nick)
        assertEquals("Kotlin – статически типизированный язык программирования", info.description)
        assertEquals("https://habr.com/ru/hubs/kotlin/articles/", info.url)
        assertNotNull(info.avatar)
        assertTrue(info.avatar!!.url.startsWith("https://habrastorage.org/"))
    }

    @Test
    fun `parsePosts handles atom`() {
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom"><title>T</title><entry><id>tag:1</id><title>Hello</title>
            <link rel="alternate" href="https://e.com/1"/><updated>2026-01-02T03:04:05Z</updated>
            <content type="html">&lt;p&gt;Body&lt;/p&gt;</content></entry></feed>"""
        val post = RssParser.parsePosts(atom).single()

        assertEquals("tag:1", post.id)
        assertEquals("Hello\n\nBody", post.text)
        assertEquals("https://e.com/1", post.url)
    }

    @Test
    fun `supports is shape based`() {
        val skraper = RssSkraper()
        listOf(
            "https://habr.com/ru/rss/hubs/kotlin/articles/?fl=ru", "https://a.com/feed", "https://a.com/feed/",
            "https://a.com/x.xml", "https://a.com/x.atom", "https://a.com/x.rss"
        ).forEach { assertTrue(skraper.supports(it), it) }
        listOf("https://a.com/", "https://a.com/page.html", "not a url").forEach { assertTrue(!skraper.supports(it), it) }
    }
}
