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
package ru.sokomishalov.skraper.provider.rutube

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Video
import java.time.Duration
import java.time.Instant

class RutubeParserTest {

    private val videos = fixture("rutube/channel-videos.json")

    @Test
    fun `parsePosts maps channel videos`() {
        val posts = RutubeParser.parsePosts(videos)

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("f10ccfdbe9d105bf2f77ace62f88ed59", first.id)
        assertTrue(first.text.orEmpty().startsWith("Урок 28. Функции продолжение"))
        assertTrue(first.text.orEmpty().contains("#AndroidStudio"))
        assertEquals(Instant.parse("2025-01-15T07:46:17Z"), first.publishedAt)
        assertEquals(94, first.statistics.views)
        assertEquals("https://rutube.ru/video/f10ccfdbe9d105bf2f77ace62f88ed59/", first.url)
        assertEquals("39792510", first.author?.nick)
        assertEquals("Все для программистов", first.author?.name)
        assertEquals("https://rutube.ru/channel/39792510/", first.author?.url)
    }

    @Test
    fun `parsePosts maps video media`() {
        val video = RutubeParser.parsePosts(videos).first().media.single() as Video

        assertEquals("https://rutube.ru/video/f10ccfdbe9d105bf2f77ace62f88ed59/", video.url)
        assertEquals(Duration.ofSeconds(2005), video.duration)
        assertTrue(video.thumbnail!!.url.endsWith(".jpg"))
    }

    @Test
    fun `parseNextPage follows has_next only`() {
        assertEquals("https://rutube.ru/api/video/person/39792510/?format=json&page=2", RutubeParser.parseNextPage(videos))
        assertNull(RutubeParser.parseNextPage(videos.replace("\"has_next\": true", "\"has_next\": false")))
        assertNull(RutubeParser.parseNextPage("""{"has_next": true, "next": null, "results": []}"""))
    }

    @Test
    fun `parsePageInfo maps channel`() {
        val info = RutubeParser.parsePageInfo(fixture("rutube/channel-info.json"))!!

        assertEquals("39792510", info.nick)
        assertEquals("Все для программистов", info.name)
        assertEquals("Канал с обучающими видео по программированию", info.description)
        assertEquals(263, info.statistics?.followers)
        assertEquals(28, info.statistics?.posts)
        assertTrue(info.avatar!!.url.endsWith(".jpg"))
        assertTrue(info.cover!!.url.endsWith(".jpeg"))
        assertEquals("https://rutube.ru/channel/39792510/", info.url)
    }

    @Test
    fun `parseStreamUrl reads video balancer`() {
        val url = RutubeParser.parseStreamUrl(fixture("rutube/play-options.json"))!!

        assertTrue(url.startsWith("https://bl.rutube.ru/route/f10ccfdbe9d105bf2f77ace62f88ed59.m3u8"))
        assertNull(RutubeParser.parseStreamUrl("""{"video_balancer": null}"""))
        assertNull(RutubeParser.parseStreamUrl("{}"))
    }

    @Test
    fun `parseVideoId extracts id from video urls`() {
        assertEquals("f10ccfdbe9d105bf2f77ace62f88ed59", RutubeParser.parseVideoId("https://rutube.ru/video/f10ccfdbe9d105bf2f77ace62f88ed59/"))
        assertEquals("f10ccfdbe9d105bf2f77ace62f88ed59", RutubeParser.parseVideoId("https://rutube.ru/play/embed/f10ccfdbe9d105bf2f77ace62f88ed59?x=1"))
        assertNull(RutubeParser.parseVideoId("https://rutube.ru/channel/39792510/"))
    }
}
