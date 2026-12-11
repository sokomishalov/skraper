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

        val first = posts.first()
        assertTrue(first.text.orEmpty().startsWith("#dank memes#cool memes#funny memes"))
        // the first <figure> of an article is the blog avatar, which the current mapping keeps as media
        assertEquals(2, first.media.size)
        assertEquals("https://64.media.tumblr.com/avatar_4739c9b803f7_512.pnj", first.media[0].url)
        assertEquals("https://64.media.tumblr.com/c4ce536f83a1da8623471c73cceaadc5/0ff4ddca261aafe1-df/s1280x1920/ab9ebd4e1f8784616a5435e343289b6cfebccea0.jpg", first.media[1].url)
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
