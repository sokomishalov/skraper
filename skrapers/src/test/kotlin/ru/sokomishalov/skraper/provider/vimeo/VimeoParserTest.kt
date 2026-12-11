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
package ru.sokomishalov.skraper.provider.vimeo

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Video
import java.time.Duration

class VimeoParserTest {

    @Test
    fun `parsePosts maps channel feed items`() {
        val posts = VimeoParser.parsePosts(fixture("vimeo/staffpicks-channel.rss"))

        assertEquals(10, posts.size)
        val first = posts.first()
        assertEquals("1243207212", first.id)
        assertEquals("Field of Vision - Free Lyric", first.text?.substringBefore("\n"))
        assertEquals("https://vimeo.com/channels/staffpicks/1243207212", first.url)
        assertNotNull(first.publishedAt)
        assertEquals("Field of Vision", first.author?.name)
        val video = first.media.single() as Video
        assertEquals("https://vimeo.com/1243207212", video.url)
        assertEquals(Duration.ofSeconds(1875), video.duration)
        assertTrue(video.thumbnail?.url.orEmpty().startsWith("https://i.vimeocdn.com/video/"))
    }

    @Test
    fun `parsePosts maps user feed items`() {
        val posts = VimeoParser.parsePosts(fixture("vimeo/staff-user.rss"), "staff")

        assertEquals(10, posts.size)
        assertEquals("1241393908", posts.first().id)
        assertEquals("staff", posts.first().author?.nick)
        assertEquals("https://vimeo.com/1241393908", posts.first().url)
        assertEquals("What's new from Vimeo - End of Q3 update", posts[1].text?.substringBefore("\n"))
    }

    @Test
    fun `parsePageInfo reads og tags`() {
        val info = VimeoParser.parsePageInfo(Jsoup.parse(fixture("vimeo/staff-user.html")))!!

        assertEquals("staff", info.nick)
        assertEquals("Vimeo", info.name)
        assertTrue(info.description.orEmpty().startsWith("Vimeo is the world's most innovative video experience platform"))
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://i.vimeocdn.com/portrait/"))
        assertEquals("https://vimeo.com/staff", info.url)
    }

    @Test
    fun `resolveVideo picks the highest progressive file`() {
        val config = fixture("vimeo/config-progressive-synthetic.json").readJsonNodes()!!
        val video = VimeoParser.resolveVideo(Video("https://vimeo.com/76979871"), config)

        assertEquals("https://vod-progressive.akamaized.net/example/720.mp4", video.url)
        assertEquals(Duration.ofSeconds(40), video.duration)
        assertEquals(1280.0 / 720, video.aspectRatio!!, 0.001)
        assertTrue(video.thumbnail?.url.orEmpty().startsWith("https://i.vimeocdn.com/video/"))
    }

    @Test
    fun `resolveVideo falls back to hls`() {
        val config = fixture("vimeo/config-hls.json").readJsonNodes()!!
        val video = VimeoParser.resolveVideo(Video("https://vimeo.com/76979871"), config)

        assertTrue(video.url.startsWith("https://skyfire.vimeocdn.com/"), video.url)
        assertFalse("/playlist/drm/" in video.url)
    }

    @Test
    fun `resolveVideo returns media unchanged for DRM-only hls`() {
        val media = Video("https://vimeo.com/76979871")
        assertEquals(media, VimeoParser.resolveVideo(media, fixture("vimeo/config-drm.json").readJsonNodes()!!))
    }

    @Test
    fun `resolveVideo returns media unchanged without files`() {
        val media = Video("https://vimeo.com/76979871")
        assertEquals(media, VimeoParser.resolveVideo(media, """{"video":{}}""".readJsonNodes()!!))
    }
}
