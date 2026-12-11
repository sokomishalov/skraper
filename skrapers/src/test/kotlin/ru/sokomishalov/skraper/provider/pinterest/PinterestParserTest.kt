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
package ru.sokomishalov.skraper.provider.pinterest

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image

class PinterestParserTest {

    @Test
    fun `parsePosts maps feed items`() {
        val posts = PinterestParser.parsePosts(fixture("pinterest/nasa-feed.rss"), "nasa")

        assertEquals(25, posts.size)
        val first = posts.first()
        assertEquals("142567144449130105", first.id)
        assertEquals("https://www.pinterest.com/pin/142567144449130105/", first.url)
        assertTrue(first.text.orEmpty().startsWith("NASA is returning astronauts to the Moon"))
        assertNotNull(first.publishedAt)
        assertEquals(1, first.media.size)
        assertTrue(first.media.first() is Image)
        assertTrue(first.media.first().url.startsWith("https://i.pinimg.com/"))
        assertEquals("nasa", first.author?.nick)
        assertEquals("https://www.pinterest.com/nasa/", first.author?.url)
    }

    @Test
    fun `parsePageInfo reads profile state`() {
        val info = PinterestParser.parsePageInfo(Jsoup.parse(fixture("pinterest/nasa-profile.html")), "nasa")!!

        assertEquals("nasa", info.nick)
        assertEquals("NASA", info.name)
        assertTrue(info.description.orEmpty().startsWith("Explore the universe"))
        assertEquals(557_022, info.statistics?.followers)
        assertEquals(10_555, info.statistics?.posts)
        assertEquals(5, info.statistics?.following)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://i.pinimg.com/"))
    }

    @Test
    fun `parsePageInfo falls back to og tags`() {
        val html = Jsoup.parse(fixture("pinterest/nasa-profile.html")).apply { getElementById("__PWS_INITIAL_PROPS__")?.remove() }
        val info = PinterestParser.parsePageInfo(html, "nasa")!!

        assertEquals("nasa", info.nick)
        assertEquals("NASA", info.name)
        assertTrue(info.description.orEmpty().startsWith("Explore the universe"))
    }
}
