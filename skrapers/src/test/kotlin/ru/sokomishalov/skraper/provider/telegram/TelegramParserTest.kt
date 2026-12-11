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
package ru.sokomishalov.skraper.provider.telegram

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image

class TelegramParserTest {

    private val channel = Jsoup.parse(fixture("telegram/durov-channel.html"))
    private val info = Jsoup.parse(fixture("telegram/durov-info.html"))

    @Test
    fun `parsePosts returns newest first and keeps the oldest node as the cursor`() {
        val posts = TelegramParser.parsePosts(channel)

        assertEquals(19, posts.size)
        assertEquals("/durov/584", posts.first().id)
        assertEquals("/durov/564", posts.last().id)
        assertEquals("/durov/563", TelegramParser.parseNextCursor(channel))
    }

    @Test
    fun `parsePosts maps text, stats, date, media, url and author`() {
        val first = TelegramParser.parsePosts(channel).first()

        assertTrue(first.text.orEmpty().startsWith("AI lets you build an app in minutes."))
        assertEquals(743_000, first.statistics.views)
        assertNotNull(first.publishedAt)
        assertEquals(1, first.media.size)
        assertTrue(first.media.first() is Image)
        assertTrue(first.media.first().url.startsWith("https://cdn4.telesco.pe/file/"))
        assertEquals("https://t.me/durov/584", first.url)
        assertEquals("durov", first.author?.nick)
        assertEquals("Pavel Durov", first.author?.name)
        assertEquals("https://t.me/durov", first.author?.url)
    }

    @Test
    fun `cursor filters out newer posts`() {
        val posts = TelegramParser.parsePosts(channel, cursorId = 570)

        assertEquals("/durov/570", posts.first().id)
        assertTrue(posts.all { it.id.substringAfterLast("/").toLong() <= 570 })
    }

    @Test
    fun `compact view counts keep their fraction`() {
        fun views(text: String) = TelegramParser.parsePosts(Jsoup.parse(
            """<main>
              <div class="tgme_widget_message" data-post="c/1"></div>
              <div class="tgme_widget_message" data-post="c/2"></div>
              <div class="tgme_widget_message" data-post="c/3"><span class="tgme_widget_message_views">$text</span></div>
            </main>"""
        ))[0].statistics.views

        assertEquals(2_750_000, views("2.75M"))
        assertEquals(1_200, views("1.2K"))
        assertEquals(999, views("999"))
    }

    @Test
    fun `parsePageInfo maps title, description and avatar`() {
        val page = TelegramParser.parsePageInfo(info)

        assertNotNull(page)
        assertEquals("durov", page!!.nick)
        assertEquals("Pavel Durov", page.name)
        assertFalse(page.description.isNullOrEmpty())
        assertTrue(page.avatar!!.url.startsWith("https://cdn4.telesco.pe/file/"))
    }

    @Test
    fun `null document yields nothing`() {
        assertTrue(TelegramParser.parsePosts(null).isEmpty())
        assertNull(TelegramParser.parseNextCursor(null))
        assertNull(TelegramParser.parsePageInfo(null))
    }
}
