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
package ru.sokomishalov.skraper.provider.pikabu

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * Uses SYNTHETIC fixtures (`synthetic-*.html`): pikabu.ru is behind a DDoS-Guard JS challenge (403 to
 * `/usr/bin/curl`), so the pages are hand-built with the exact markup the parser reads.
 */
class PikabuParserTest {

    private val feed = Jsoup.parse(fixture("pikabu/synthetic-feed.html"))
    private val user = Jsoup.parse(fixture("pikabu/synthetic-user.html"))
    private val community = Jsoup.parse(fixture("pikabu/synthetic-community.html"))
    private val story = Jsoup.parse(fixture("pikabu/synthetic-story.html"))

    @Test
    fun `parsePosts skips stories without id`() {
        val posts = PikabuParser.parsePosts(feed)

        assertEquals(2, posts.size)
        assertEquals("molodtsom_7348357", posts.first().id)
    }

    @Test
    fun `hasArticles is true for any article, even when no story has an id`() {
        assertTrue(PikabuParser.hasArticles(feed))
        assertTrue(PikabuParser.hasArticles(Jsoup.parse("<html><body><article class=\"story_ad\"></article></body></html>")))
        assertTrue(PikabuParser.parsePosts(Jsoup.parse("<html><body><article class=\"story_ad\"></article></body></html>")).isEmpty())
        assertFalse(PikabuParser.hasArticles(user))
        assertFalse(PikabuParser.hasArticles(null))
    }

    @Test
    fun `parsePosts maps text, date, stats, url and author`() {
        val first = PikabuParser.parsePosts(feed).first()

        assertEquals("Молодцом\n\nПервый абзац", first.text)
        assertEquals("2026-12-01T07:00:00Z", first.publishedAt.toString())
        assertEquals(1250, first.statistics.likes)
        assertEquals(87, first.statistics.comments)
        assertEquals("https://pikabu.ru/story/molodtsom_7348357", first.url)
        assertEquals("admin", first.author?.nick)
        assertEquals("https://pikabu.ru/@admin", first.author?.url)
    }

    @Test
    fun `parsePosts maps image and video blocks`() {
        val first = PikabuParser.parsePosts(feed).first()

        assertEquals(2, first.media.size)
        val image = first.media[0] as Image
        assertEquals("https://cs12.pikabu.ru/post_img/2026/12/01/img_1.jpg", image.url)
        assertEquals(2.0, image.aspectRatio!!, 0.001)
        val video = first.media[1] as Video
        assertEquals("https://cs12.pikabu.ru/video/2026/12/01/vid_1.webm", video.url)
        assertEquals(25L, video.duration?.seconds)
        assertEquals("https://cs12.pikabu.ru/video/2026/12/01/vid_1.jpg", video.thumbnail?.url)
    }

    @Test
    fun `parsePosts keeps negative ratings and title-only captions`() {
        val second = PikabuParser.parsePosts(feed)[1]

        assertEquals(-5, second.statistics.likes)
        assertNull(second.statistics.comments)
        assertEquals("Только текст", second.text?.substringBefore("\n\n"))
        assertTrue(second.media.isEmpty())
    }

    @Test
    fun `parsePageInfo maps a user`() {
        val info = PikabuParser.parsePageInfo(user, isCommunity = false)!!

        assertEquals("admin", info.nick)
        assertEquals("admin", info.name)
        assertEquals(12345, info.statistics!!.followers)
        assertEquals(1234, info.statistics!!.posts)
        assertEquals("https://cs12.pikabu.ru/avatars/1/x1.jpg", info.avatar?.url)
        assertEquals("https://cs12.pikabu.ru/cover.jpg", info.cover?.url)
    }

    @Test
    fun `parsePageInfo maps a community`() {
        val info = PikabuParser.parsePageInfo(community, isCommunity = true)!!

        assertEquals("cats", info.nick)
        assertEquals("Кошки", info.name)
        assertEquals(4321, info.statistics!!.posts)
        assertEquals(98765, info.statistics!!.followers)
        assertEquals("https://cs12.pikabu.ru/communities/cats.jpg", info.avatar?.url)
        assertEquals("https://cs12.pikabu.ru/community_cover.jpg", info.cover?.url)
        assertNull(PikabuParser.parsePageInfo(null, isCommunity = true))
    }

    @Test
    fun `parseVideo reads the player of a story page`() {
        val video = PikabuParser.parseVideo(story)!!

        assertEquals("https://cs12.pikabu.ru/video/2026/12/01/vid_1.webm", video.url)
        assertEquals(1.5, video.aspectRatio!!, 0.001)
        assertNull(PikabuParser.parseVideo(user))
    }
}
