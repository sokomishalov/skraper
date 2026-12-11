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
package ru.sokomishalov.skraper.provider.ifunny

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * `memes-user.html` is `https://ifunny.co/user/memes`, `memes-catalog.html` is `https://ifunny.co/memes/page`,
 * both captured with `/usr/bin/curl` with everything but the `window.__INITIAL_STATE__` script stripped.
 */
class IFunnyParserTest {

    private val user = Jsoup.parse(fixture("ifunny/memes-user.html"))
    private val catalog = Jsoup.parse(fixture("ifunny/memes-catalog.html"))

    @Test
    fun `parsePosts maps a user feed`() {
        val posts = IFunnyParser.parsePosts(user)

        assertEquals(9, posts.size)
        val first = posts.first()
        assertEquals("u9qyZnqAD", first.id)
        assertTrue(first.text.orEmpty().startsWith("When someone has explained something"))
        assertEquals(1773155015L, first.publishedAt?.epochSecond)
        assertEquals(24, first.statistics.likes)
        assertEquals(0, first.statistics.comments)
        assertTrue(first.media.single() is Image)
        assertEquals("https://img.getfn.io/images/3a0ccb3d58dcf53b1f4f6d3d4a8859fa22a48b358216af8e69c0b7ea3d04fec9_1.jpg", first.media.single().url)
        assertEquals(1080.0 / 1218.0, (first.media.single() as Image).aspectRatio!!, 0.001)
        assertEquals("https://ifunny.co/picture/u9qyZnqAD", first.url)
        assertEquals("memes", first.author?.nick)
        assertEquals("https://ifunny.co/user/memes", first.author?.url)
    }

    @Test
    fun `parsePosts maps pictures and videos of a catalog`() {
        val posts = IFunnyParser.parsePosts(catalog)

        assertEquals(8, posts.size)
        assertEquals(3, posts.count { it.media.single() is Image })
        assertEquals(5, posts.count { it.media.single() is Video })
    }

    @Test
    fun `parsePageInfo maps user data`() {
        val info = IFunnyParser.parsePageInfo(user)!!

        assertEquals("memes", info.nick)
        assertEquals("memes", info.description)
        assertEquals(36795, info.statistics!!.followers)
        assertEquals(1, info.statistics!!.following)
        assertTrue(info.avatar!!.url.startsWith("https://imageproxy.getfn.io/crop:square,resize:400x"))
        assertEquals("https://imageproxy.getfn.io/noop/user_covers/21a7d6cfd90940fc5f41af7e4f70903e4e71cbb1_0.jpg", info.cover?.url)
    }

    @Test
    fun `pages without state yield nothing`() {
        assertTrue(IFunnyParser.parsePosts(Jsoup.parse("<html></html>")).isEmpty())
        assertNull(IFunnyParser.parsePageInfo(null))
    }
}
