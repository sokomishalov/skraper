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
package ru.sokomishalov.skraper.provider.odnoklassniki

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * `milota.html` is `https://ok.ru/milota` captured with `/usr/bin/curl`, trimmed to the og head and the first ten feed items.
 * `video-3944589167241.html` is `https://ok.ru/video/3944589167241` trimmed to the og tags and the `OKVideo` player block
 * (capturer IPs scrubbed to 0.0.0.0).
 */
class OdnoklassnikiParserTest {

    private val page = Jsoup.parse(fixture("odnoklassniki/milota.html"))
    private val video = Jsoup.parse(fixture("odnoklassniki/video-3944589167241.html"))

    @Test
    fun `parsePosts maps feed items`() {
        val posts = OdnoklassnikiParser.parsePosts(page)

        assertEquals(10, posts.size)
        val first = posts.first()
        assertEquals("030200002f81bbd3008900007caf76e66689", first.id)
        assertNull(first.text)
        assertTrue(posts[2].text.orEmpty().startsWith("У каждой женщины есть украшение, которое"))
        assertEquals(1, first.media.size)
        assertTrue(first.media.single() is Image)
        assertTrue(first.media.single().url.startsWith("https://vki999.okcdn.ru/i?r="), first.media.single().url)
        assertEquals("https://ok.ru/milota/topic/158760778884489", first.url)
        assertEquals("milota", first.author?.nick)
        assertEquals("Мурлыка! Кошки, коты и котята.", first.author?.name)
        assertEquals("https://ok.ru/milota", first.author?.url)
    }

    @Test
    fun `media urls are absolute and never double the scheme`() {
        val urls = OdnoklassnikiParser.parsePosts(page).flatMap { it.media }.map { it.url }

        assertTrue(urls.isNotEmpty())
        assertTrue(urls.all { it.startsWith("https://") && "https:https:" !in it && "https://https" !in it }, urls.toString())
    }

    @Test
    fun `parsePosts maps like, comment and reshare counters`() {
        val posts = OdnoklassnikiParser.parsePosts(page)

        assertEquals(10, posts.size)
        // an empty comment counter means no comments yet; only item 9 has comments
        assertEquals(0, posts.first().statistics.comments)
        assertEquals(posts.count { (it.statistics.comments ?: 0) > 0 }, 1)
        assertTrue((posts[8].statistics.comments ?: 0) > 0)
    }

    @Test
    fun `parseVideo reads the best mp4 of the player options`() {
        val media = OdnoklassnikiParser.parseVideo(video, Video("https://ok.ru/video/3944589167241"))!!

        assertTrue(media.url.startsWith("https://vd196.okcdn.ru/?"), media.url)
        assertTrue("type=3" in media.url) // the "hd" rendition
        assertEquals(68L, media.duration?.seconds)
        assertTrue(media.thumbnail!!.url.startsWith("https://iv.okcdn.ru/videoPreview"))
        assertNull(OdnoklassnikiParser.parseVideo(Jsoup.parse("<html></html>"), Video("https://ok.ru/video/1")))
        assertNull(OdnoklassnikiParser.parseVideo(null, Video("https://ok.ru/video/1")))
    }

    @Test
    fun `parsePageInfo reads og tags`() {
        val info = OdnoklassnikiParser.parsePageInfo(page)!!

        assertEquals("52234248454281", info.nick)
        assertEquals("Мурлыка! Кошки, коты и котята.", info.name)
        assertTrue(info.description.orEmpty().contains("Добрая группа"))
        assertTrue(info.avatar!!.url.startsWith("https://vki999.okcdn.ru/i?r="))
        assertNull(OdnoklassnikiParser.parsePageInfo(null))
    }
}
