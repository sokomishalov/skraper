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
package ru.sokomishalov.skraper.provider.coub

import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Video

/**
 * `haladdin-timeline.json` is `/api/v2/timeline/channel/haladdin?order_by=newest&page=1&scope=all&permalink=haladdin`,
 * `haladdin-channel.json` is `/api/v2/channels/haladdin`, all captured with `/usr/bin/curl`.
 */
class CoubParserTest {

    private val timeline = fixture("coub/haladdin-timeline.json").readJsonNodes()
    private val channel = fixture("coub/haladdin-channel.json").readJsonNodes()

    @Test
    fun `parsePosts maps ids, text, date and stats`() {
        val posts = CoubParser.parsePosts(timeline)

        assertEquals(10, posts.size)
        val first = posts.first()
        assertEquals("1300746137", first.id)
        assertEquals("Как тебе такое, Илон Гавкс?!", first.text)
        assertEquals("2026-10-21T18:48:50Z", first.publishedAt.toString())
        assertEquals(2525, first.statistics.views)
        assertEquals(27, first.statistics.likes)
        assertEquals(1, first.statistics.comments)
        assertEquals(5, first.statistics.reposts)
    }

    @Test
    fun `parsePosts maps video, url and author`() {
        val first = CoubParser.parsePosts(timeline).first()

        val video = first.media.single() as Video
        assertTrue(video.url.contains("coub-hd.mp4"))
        assertEquals(10L, video.duration?.seconds)
        assertEquals(480.0 / 852.0, video.aspectRatio!!, 0.001)
        assertTrue(video.thumbnail!!.url.contains("coub-poster.jpg"))
        assertEquals("https://coub.com/view/4le5fsu", first.url)
        assertEquals("funnyanimal", first.author?.nick)
        assertEquals("https://coub.com/funnyanimal", first.author?.url)
    }

    @Test
    fun `parsePosts of an empty page is empty`() {
        assertTrue(CoubParser.parsePosts("""{"page":9,"coubs":[]}""".readJsonNodes()).isEmpty())
        assertTrue(CoubParser.parsePosts(null).isEmpty())
    }

    @Test
    fun `parsePageInfo maps the channel json`() {
        val info = CoubParser.parsePageInfo(channel)!!

        assertEquals("haladdin", info.nick)
        assertEquals("Haladdin", info.name)
        assertNull(info.description) // the channel has an empty description
        assertEquals(4, info.statistics?.followers)
        assertEquals(14, info.statistics?.posts)
        assertEquals(11, info.statistics?.following)
        assertTrue(info.avatar!!.url.startsWith("https://attachments-cdn-s.coub.com/coub_storage/channel/cw_avatar/"))
        assertFalse("%{version}" in info.avatar!!.url)
        assertNull(CoubParser.parsePageInfo(null))
    }

    @Test
    fun `parseVideo maps the direct cdn file of a single coub`() {
        val video = CoubParser.parseVideo(fixture("coub/coub-33nsi8.json").readJsonNodes())!!

        assertTrue(video.url.startsWith("https://attachments-cdn-s.coub.com/") && video.url.endsWith(".mp4"))
        assertEquals(10L, video.duration?.seconds)
        assertEquals(1280.0 / 954.0, video.aspectRatio!!, 0.001)
        assertNull(CoubParser.parseVideo("""{"id":1}""".readJsonNodes()))
        assertNull(CoubParser.parseVideo(null))
    }
}
