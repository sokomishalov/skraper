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
 * `mrbeast-videos.html` (channel /videos tab, `lockupViewModel` entries) and `search-videos.html`
 * (`videoRenderer` entries of a search results page) are real captures trimmed to the parts the parser reads.
 * `mrbeast-page.html` is a real channel page trimmed to its `metadata` and `header` blocks of `ytInitialData`.
 */
class YoutubeParserTest {

    private val now = Instant.parse("2026-12-11T12:00:00Z")
    private val channelVideos = Jsoup.parse(fixture("youtube/mrbeast-videos.html"))
    private val search = Jsoup.parse(fixture("youtube/search-videos.html"))
    private val channel = Jsoup.parse(fixture("youtube/mrbeast-page.html"))

    @Test
    fun `parsePosts maps lockup view models of a channel videos tab`() {
        val posts = YoutubeParser.parsePosts(channelVideos, now)

        assertEquals(4, posts.size)
        val first = posts.first()
        assertEquals("6C-xmYnZ_Rc", first.id)
        assertEquals("Drive Around Earth In Lamborghini, Keep It!", first.text)
        assertEquals(135_000_000, first.statistics.views)
        assertEquals(now.minus(Duration.ofDays(12)), first.publishedAt)
        assertEquals("https://www.youtube.com/watch?v=6C-xmYnZ_Rc", first.url)
        assertEquals("MrBeast", first.author?.name)
        assertEquals("MrBeast", first.author?.nick)
        assertEquals("https://www.youtube.com/channel/UCX6OQ3DkcsbYNE6H8uQQuVA", first.author?.url)
        val video = first.media.single() as Video
        assertEquals(first.url, video.url)
        assertEquals(Duration.ofMinutes(49).plusSeconds(40), video.duration)
        assertTrue(video.thumbnail!!.url.startsWith("https://i.ytimg.com/vi/6C-xmYnZ_Rc/"))
        assertTrue(posts.all { it.id.isNotBlank() && it.text?.isNotBlank() == true })
    }

    @Test
    fun `parsePosts maps video renderers of search results`() {
        val posts = YoutubeParser.parsePosts(search, now)

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("tAGnKpE4NCI", first.id)
        assertEquals("Metallica: Nothing Else Matters (Official Music Video)", first.text)
        assertEquals(1_720_618_461, first.statistics.views)
        assertEquals("https://www.youtube.com/watch?v=tAGnKpE4NCI", first.url)
        assertEquals("Metallica", first.author?.name)
        assertEquals("https://www.youtube.com/channel/UCbulh9WdLtEXiooRcYK7SWw", first.author?.url)
        assertEquals(Duration.ofMinutes(6).plusSeconds(26), (first.media.single() as Video).duration)
        // "17y ago" abbreviated relative time
        assertEquals(now.minus(Duration.ofDays(17 * 365L)), first.publishedAt)
        assertNotNull(posts[1].publishedAt) // "5mo ago"
        // @handle channels carry the handle as nick; /channel/<id> ones have none
        assertNull(first.author?.nick)
        val handleAuthor = posts.mapNotNull { it.author }.single { it.url?.endsWith("/@MUSIK-NEAZIXNH") == true }
        assertEquals("MUSIK-NEAZIXNH", handleAuthor.nick)
    }

    @Test
    fun `parsePageInfo maps a real channel page`() {
        val info = YoutubeParser.parsePageInfo(channel)!!

        assertEquals("MrBeast", info.nick)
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
