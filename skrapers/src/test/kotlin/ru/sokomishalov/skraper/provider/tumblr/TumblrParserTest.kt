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
package ru.sokomishalov.skraper.provider.tumblr

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture

/**
 * `thedankest.html` is `https://thedankest.tumblr.com` captured with `/usr/bin/curl`, scripts/styles/svgs stripped.
 */
class TumblrParserTest {

    private val page = Jsoup.parse(fixture("tumblr/thedankest.html"))

    @Test
    fun `parsePosts reads ids, url and author from articles`() {
        val posts = TumblrParser.parsePosts(page)

        assertEquals(17, posts.size) // every <article> of the page
        assertEquals("831668123323252736", posts.first().id)
        assertEquals("https://www.tumblr.com/thedankest/831668123323252736", posts.first().url)
        assertEquals("thedankest", posts.first().author?.nick)
        assertEquals("https://www.tumblr.com/thedankest", posts.first().author?.url)
    }

    @Test
    fun `parsePosts maps media and tag text`() {
        val posts = TumblrParser.parsePosts(page)

        assertTrue(posts.sumOf { it.media.size } > 0)
        assertTrue(posts.flatMap { it.media }.all { it.url.startsWith("https://") })
        assertTrue(posts.any { it.text.orEmpty().isNotBlank() })
    }

    @Test
    fun `parsePageInfo reads profile meta tags`() {
        val info = TumblrParser.parsePageInfo(page)

        assertEquals("thedankest", info.nick)
        assertEquals("Dank Memes (@thedankest) on Tumblr", info.name)
        assertEquals("only the most quality of memes", info.description)
        assertEquals("https://64.media.tumblr.com/avatar_4739c9b803f7_128.pnj", info.avatar?.url)
        assertEquals(1.0, info.avatar?.aspectRatio!!, 0.001)
    }
}
