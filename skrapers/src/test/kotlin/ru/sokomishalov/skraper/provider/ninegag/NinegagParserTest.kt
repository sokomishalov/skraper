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
package ru.sokomishalov.skraper.provider.ninegag

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * Uses SYNTHETIC fixtures (`synthetic-*.html`): 9gag.com answers 403 to `/usr/bin/curl` from this machine
 * (the live skraper test goes through the Ktor client), so the pages are hand-built with the exact
 * `window._config = JSON.parse("...")` shape the parser reads.
 */
class NinegagParserTest {

    private val section = Jsoup.parse(fixture("ninegag/synthetic-section.html"))
    private val post = Jsoup.parse(fixture("ninegag/synthetic-post.html"))

    @Test
    fun `parsePosts maps id, text, date, stats and url`() {
        val posts = NinegagParser.parsePosts(section)

        assertEquals(2, posts.size)
        val first = posts.first()
        assertEquals("aQ1LGEq", first.id)
        assertEquals("Synthetic picture post", first.text)
        assertEquals(1797000000L, first.publishedAt?.epochSecond)
        assertEquals(100, first.statistics.likes)
        assertEquals(7, first.statistics.comments)
        assertEquals("https://9gag.com/gag/aQ1LGEq", first.url)
    }

    @Test
    fun `parsePosts maps picture and video media`() {
        val (picture, video) = NinegagParser.parsePosts(section)

        val image = picture.media.single() as Image
        assertEquals("https://img-9gag-fun.9cache.com/photo/aQ1LGEq_460s.jpg", image.url)
        assertEquals(2.0, image.aspectRatio!!, 0.001)

        val clip = video.media.single() as Video
        assertEquals("https://img-9gag-fun.9cache.com/photo/a9RxgGZ_460sv.mp4", clip.url)
        assertEquals(12L, clip.duration?.seconds)
    }

    @Test
    fun `parseNextCursor and parsePageInfo`() {
        assertEquals("after=aQ1LGEq%2Ca9RxgGZ&c=2", NinegagParser.parseNextCursor(section))

        val info = NinegagParser.parsePageInfo(section)!!
        assertEquals("meme", info.nick)
        assertEquals("Meme", info.name)
        assertEquals("https://miscmedia-9gag-fun.9cache.com/images/section/meme.png", info.avatar?.url)
    }

    @Test
    fun `parseVideo finds the video of a single post page`() {
        val video = NinegagParser.parseVideo(post)

        assertTrue(video is Video)
        assertEquals("https://img-9gag-fun.9cache.com/photo/a9RxgGZ_460sv.mp4", video!!.url)
    }

    @Test
    fun `null or foreign documents yield nothing`() {
        assertTrue(NinegagParser.parsePosts(null).isEmpty())
        assertNull(NinegagParser.parsePageInfo(Jsoup.parse("<html></html>")))
        assertNull(NinegagParser.parseVideo(null))
        assertEquals("", NinegagParser.parseNextCursor(null))
    }

    @Test
    fun `explicit JSON null cursor means no next page`() {
        val document = Jsoup.parse("<html><head><script>window._config = JSON.parse(\"{\\\"data\\\":{\\\"nextCursor\\\":null}}\");</script></head></html>")
        assertEquals("", NinegagParser.parseNextCursor(document))
    }
}
