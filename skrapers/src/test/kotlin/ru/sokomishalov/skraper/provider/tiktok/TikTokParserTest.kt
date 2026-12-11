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
package ru.sokomishalov.skraper.provider.tiktok

import org.jsoup.Jsoup
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Video
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TikTokParserTest {

    private val embed = Jsoup.parse(fixture("tiktok/nasa-embed.html"))

    @Test
    fun `parsePosts maps videoList`() {
        val posts = TikTokParser.parsePosts(embed, "nasa")

        assertEquals(11, posts.size)
        assertTrue(posts.all { !it.url.isNullOrBlank() && !it.author?.nick.isNullOrBlank() })
        val first = posts.first()
        assertEquals("7665075736742530317", first.id)
        assertEquals("Something big just landed on TikTok.", first.text)
        assertEquals(3_100_000, first.statistics.views)
        assertEquals(Instant.ofEpochSecond(7665075736742530317L ushr 32), first.publishedAt)
        assertEquals("https://www.tiktok.com/@nasa/video/7665075736742530317", first.url)
        assertEquals("nasa", first.author?.nick)
        assertEquals("https://www.tiktok.com/@nasa", first.author?.url)

        val video = first.media.single() as Video
        assertTrue(video.url.startsWith("https://v45.tiktokcdn.com/"))
        assertEquals(720.0 / 1280.0, video.aspectRatio)
        assertTrue(video.thumbnail?.url.orEmpty().contains("tiktokcdn.com"))
    }

    @Test
    fun `parsePageInfo maps userInfo`() {
        val info = TikTokParser.parsePageInfo(embed, "nasa")

        assertEquals("nasa", info?.nick)
        assertEquals("NASA", info?.name)
        assertEquals("Making the seemingly impossible, possible.✨", info?.description)
        assertEquals(2_600_000, info?.statistics?.followers)
        assertEquals(23, info?.statistics?.following)
        assertTrue(info?.avatar?.url.orEmpty().startsWith("https://p19-common-sign.tiktokcdn.com/"))
        assertEquals("https://www.tiktok.com/@nasa", info?.url)
    }

    @Test
    fun `unknown user or missing state yields nothing`() {
        assertTrue(TikTokParser.parsePosts(embed, "someoneelse").isEmpty())
        assertNull(TikTokParser.parsePageInfo(embed, "someoneelse"))
        assertTrue(TikTokParser.parsePosts(null, "nasa").isEmpty())
    }

    @Test
    fun `item without playAddr falls back to the post page url`() {
        val html = """<script id="__FRONTITY_CONNECT_STATE__" type="application/json">
            {"source":{"data":{"/embed/@bob":{"videoList":[{"id":"7665075736742530317","desc":"x","width":720,"height":1280}]}}}}
            </script>"""

        val video = TikTokParser.parsePosts(Jsoup.parse(html), "bob").single().media.single()

        assertEquals("https://www.tiktok.com/@bob/video/7665075736742530317", video.url)
    }
}
