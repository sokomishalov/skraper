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
package ru.sokomishalov.skraper.internal.parse

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class FeedTest {

    @Test
    fun `parseFeed rss2`() {
        val feed = parseFeed(fixture("parse/sample.rss"))
        assertEquals("Sample Feed", feed.title)
        assertEquals("Sample description", feed.description)
        assertEquals("https://example.com/", feed.link)
        assertEquals("https://example.com/logo.png", feed.image)
        assertEquals(2, feed.items.size)

        val first = feed.items[0]
        assertEquals("post-1", first.id)
        assertEquals("First post", first.title)
        assertEquals("https://example.com/1", first.link)
        assertEquals(Instant.parse("2025-06-10T04:00:00Z"), first.publishedAt)
        assertEquals("Alice", first.author)
        assertEquals("<p>Hello <b>world</b></p><p>Second</p>", first.html)
        assertEquals(listOf(Image("https://example.com/a.jpg")), first.enclosures)

        val second = feed.items[1]
        assertEquals("https://example.com/2", second.id)
        assertEquals(Instant.parse("2025-01-01T10:00:00Z"), second.publishedAt)
        assertEquals(listOf(Video("https://example.com/v.mp4")), second.enclosures)
    }

    @Test
    fun `parseFeed atom`() {
        val feed = parseFeed(fixture("parse/sample.atom"))
        assertEquals("Atom Feed", feed.title)
        assertEquals("Atom sub", feed.description)
        assertEquals("https://example.com/", feed.link)
        assertEquals("https://example.com/atom-logo.png", feed.image)

        val entry = feed.items[0]
        assertEquals("tag:example.com,2025:1", entry.id)
        assertEquals("https://example.com/e1", entry.link)
        assertEquals(Instant.parse("2025-06-10T04:00:00Z"), entry.publishedAt)
        assertEquals("Bob", entry.author)
        assertEquals("<p>Body</p>", entry.html)
        assertEquals(listOf(Image("https://example.com/t.jpg")), entry.enclosures)
    }

    @Test
    fun `parseFeed falls back to updated`() {
        val entry = parseFeed(fixture("parse/sample.atom")).items[1]
        assertEquals("https://example.com/e2", entry.link)
        assertEquals(Instant.parse("2025-07-01T10:30:00Z"), entry.publishedAt)
        assertEquals("Sum", entry.html)
    }

    @Test
    fun `parseFeed tolerates garbage dates and empty input`() {
        val feed = parseFeed("<rss><channel><item><title>x</title><pubDate>nope</pubDate></item></channel></rss>")
        assertNull(feed.items.single().publishedAt)
        assertEquals(0, parseFeed("").items.size)
    }

    @Test
    fun htmlToText() {
        assertEquals("Hello world", "<p>Hello <b>world</b></p>".htmlToText())
        assertEquals("a\nb", "<p>a</p><p>b</p>".htmlToText())
        assertEquals("a\nb", "a<br>b".htmlToText())
    }

    @Test
    fun `parseFeed rss dates zoneless and numeric offset`() {
        fun date(d: String) = parseFeed("<rss><channel><item><title>x</title><pubDate>$d</pubDate></item></channel></rss>").items.single().publishedAt
        assertEquals(Instant.parse("2024-01-01T10:00:00Z"), date("Mon, 01 Jan 2024 10:00:00"))
        assertEquals(Instant.parse("2024-01-01T10:00:00Z"), date("Mon, 01 Jan 2024 10:00:00 +0000"))
        assertEquals(Instant.parse("2024-01-01T08:00:00Z"), date("Mon, 1 Jan 2024 10:00 +0200"))
        assertEquals(Instant.parse("2024-01-01T10:00:00Z"), date("Mon, 1 Jan 2024 10:00 GMT"))
    }
}
