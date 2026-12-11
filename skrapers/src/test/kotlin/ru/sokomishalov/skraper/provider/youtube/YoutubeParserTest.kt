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
package ru.sokomishalov.skraper.provider.youtube

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Video
import java.time.Duration
import java.time.Instant

/**
 * `synthetic-videos.html` is SYNTHETIC: the live /@user/videos page now ships `lockupViewModel` entries
 * instead of the `videoRenderer`/`gridVideoRenderer` the current mapping reads. `mrbeast-page.html` is a
 * real channel page captured with curl, trimmed to its `metadata` and `header` blocks of `ytInitialData`.
 */
class YoutubeParserTest {

    private val now = Instant.parse("2026-12-11T12:00:00Z")
    private val videos = Jsoup.parse(fixture("youtube/synthetic-videos.html"))
    private val channel = Jsoup.parse(fixture("youtube/mrbeast-page.html"))

    @Test
    fun `parsePosts maps grid and list video renderers`() {
        val posts = YoutubeParser.parsePosts(videos, now)

        assertEquals(2, posts.size)
        val grid = posts.first { it.id == "vid00000001" }
        assertEquals("First synthetic video", grid.text)
        assertEquals(1234, grid.statistics.views)
        assertEquals(now.minus(Duration.ofDays(3)), grid.publishedAt)
        assertEquals("https://www.youtube.com/watch?v=vid00000001", grid.url)
        assertNull(grid.author)
        val video = grid.media.single() as Video
        assertEquals(grid.url, video.url)
        assertEquals(Duration.ofMinutes(12).plusSeconds(34), video.duration)
        assertEquals("https://i.ytimg.com/vi/vid00000001/hq.jpg", video.thumbnail?.url)

        val list = posts.first { it.id == "vid00000002" }
        assertEquals(Duration.ofHours(1).plusMinutes(2).plusSeconds(3), (list.media.single() as Video).duration)
        assertEquals("Synthetic Channel", list.author?.name)
        assertEquals("https://www.youtube.com/@SyntheticChannel", list.author?.url)
    }

    @Test
    fun `parsePageInfo maps a real channel page`() {
        val info = YoutubeParser.parsePageInfo(channel)!!

        assertEquals("http://www.youtube.com/@MrBeast", info.nick) // vanityChannelUrl is only stripped of "/user/"
        assertEquals("MrBeast", info.name)
        assertFalse(info.description.isNullOrEmpty())
        assertNotNull(info.avatar)
        assertTrue(info.avatar!!.url.startsWith("https://"))
        assertEquals(530_000_000, info.statistics?.followers)
    }

    @Test
    fun `missing page yields nothing`() {
        assertTrue(YoutubeParser.parsePosts(null).isEmpty())
        assertNull(YoutubeParser.parsePageInfo(null))
    }

    @Test
    fun `parsePlayerVideo maps the muxed mp4 of a real android_vr player response`() {
        val video = YoutubeParser.parsePlayerVideo(fixture("youtube/player-response.json").readJsonNodes())

        assertNotNull(video)
        assertTrue(video!!.url.startsWith("https://") && "googlevideo.com/videoplayback" in video.url)
        assertEquals(640.0 / 360.0, video.aspectRatio)
        assertEquals(Duration.ofMillis(213089), video.duration)
    }

    @Test
    fun `parsePlayerVideo picks the highest resolution mp4 with a url`() {
        val player = """{"streamingData":{"formats":[
            {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://v/low","width":640,"height":360},
            {"mimeType":"video/webm; codecs=\"vp9\"","url":"https://v/webm","width":1920,"height":1080},
            {"mimeType":"video/mp4; codecs=\"avc1\"","signatureCipher":"s=x","width":1920,"height":1080},
            {"mimeType":"video/mp4; codecs=\"avc1\"","url":"https://v/hd","width":1280,"height":720,"approxDurationMs":"5000"}
        ]}}""".readJsonNodes()

        val video = YoutubeParser.parsePlayerVideo(player)

        assertEquals("https://v/hd", video?.url)
        assertEquals(Duration.ofSeconds(5), video?.duration)
    }

    @Test
    fun `parsePlayerVideo returns null when there are no streams`() {
        assertNull(YoutubeParser.parsePlayerVideo("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}""".readJsonNodes()))
        assertNull(YoutubeParser.parsePlayerVideo(null))
    }

    @Test
    fun `parseVideoId handles watch, short link, shorts and embed urls`() {
        assertEquals("dQw4w9WgXcQ", YoutubeParser.parseVideoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1"))
        assertEquals("dQw4w9WgXcQ", YoutubeParser.parseVideoId("https://youtu.be/dQw4w9WgXcQ?si=x"))
        assertEquals("dQw4w9WgXcQ", YoutubeParser.parseVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertEquals("dQw4w9WgXcQ", YoutubeParser.parseVideoId("https://www.youtube.com/embed/dQw4w9WgXcQ?rel=0"))
        assertNull(YoutubeParser.parseVideoId("https://www.youtube.com/@MrBeast"))
    }
}
