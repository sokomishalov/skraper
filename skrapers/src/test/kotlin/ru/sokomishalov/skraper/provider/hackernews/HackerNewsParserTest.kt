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
package ru.sokomishalov.skraper.provider.hackernews

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import java.time.Instant

class HackerNewsParserTest {

    @Test
    fun `parsePosts maps front page hits`() {
        val posts = HackerNewsParser.parsePosts(fixture("hackernews/front.json"))

        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("50852005", first.id)
        assertEquals(
            "Dario Amodei wants to destroy open LLMs through the TRACE Act?\nhttps://impidev.substack.com/p/anthropic-ceo-dario-amodei-wants",
            first.text
        )
        assertEquals(Instant.ofEpochSecond(1796992085), first.publishedAt)
        assertEquals(1227, first.statistics.likes)
        assertEquals(534, first.statistics.comments)
        assertEquals("https://news.ycombinator.com/item?id=50852005", first.url)
        assertEquals("theorchid", first.author?.nick)
        assertEquals("https://news.ycombinator.com/user?id=theorchid", first.author?.url)
        assertTrue(first.media.isEmpty())
    }

    @Test
    fun `parsePosts uses story text of ask posts as plain text`() {
        val first = HackerNewsParser.parsePosts(fixture("hackernews/ask.json")).first()

        assertTrue(first.text.orEmpty().startsWith("Ask HN: I’m an FCC Commissioner"))
        assertTrue(first.text.orEmpty().contains("Hi everyone"))
        assertTrue("<p>" !in first.text.orEmpty())
    }

    @Test
    fun `parseTotalPages reads nbPages`() {
        assertEquals(6, HackerNewsParser.parseTotalPages(fixture("hackernews/front.json")))
        assertNull(HackerNewsParser.parseTotalPages("{}"))
    }

    @Test
    fun `parsePageInfo reads firebase user`() {
        val info = HackerNewsParser.parsePageInfo(fixture("hackernews/user.json"))!!

        assertEquals("pg", info.nick)
        assertEquals("Bug fixer.", info.description)
        assertEquals("https://news.ycombinator.com/user?id=pg", info.url)
        assertNull(info.avatar)
        assertNull(HackerNewsParser.parsePageInfo("null"))
    }

    @Test
    fun `parseListQuery maps urls to algolia queries`() {
        fun q(url: String) = HackerNewsParser.parseListQuery(url)

        assertEquals(HackerNewsParser.ListQuery("search", "front_page"), q("https://news.ycombinator.com/news"))
        assertEquals(HackerNewsParser.ListQuery("search", "front_page"), q("https://news.ycombinator.com/"))
        assertEquals(HackerNewsParser.ListQuery("search_by_date", "story"), q("https://news.ycombinator.com/newest"))
        assertEquals(HackerNewsParser.ListQuery("search_by_date", "ask_hn"), q("https://news.ycombinator.com/ask"))
        assertEquals(HackerNewsParser.ListQuery("search_by_date", "show_hn"), q("https://news.ycombinator.com/show"))
        assertEquals(HackerNewsParser.ListQuery("search_by_date", "story,author_pg"), q("https://news.ycombinator.com/submitted?id=pg"))
        assertNull(q("https://news.ycombinator.com/submitted"))
        assertNull(q("https://news.ycombinator.com/item?id=1"))
    }

    @Test
    fun `parseUserId reads id param`() {
        assertEquals("pg", HackerNewsParser.parseUserId("https://news.ycombinator.com/user?id=pg"))
        assertEquals("pg", HackerNewsParser.parseUserId("/user?id=pg&x=1"))
        assertNull(HackerNewsParser.parseUserId("https://news.ycombinator.com/news"))
    }

    @Test
    fun `supports news ycombinator host only`() {
        val skraper = HackerNewsSkraper()
        assertTrue(skraper.supports("https://news.ycombinator.com/news"))
        assertTrue(!skraper.supports("https://ycombinator.com/news"))
    }
}
