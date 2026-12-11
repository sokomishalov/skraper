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
package ru.sokomishalov.skraper.provider.flickr

import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image

/**
 * Uses SYNTHETIC fixtures (`synthetic-*.json`): the API key hard-coded in [FlickrSkraper] is rejected by
 * Flickr today (`Invalid API Key`), so the responses are hand-built with the exact shape the parser reads.
 */
class FlickrParserTest {

    private val photos = fixture("flickr/synthetic-photos.json").readJsonNodes()
    private val person = fixture("flickr/synthetic-person.json").readJsonNodes()
    private val sizes = fixture("flickr/synthetic-sizes.json").readJsonNodes()

    @Test
    fun `parsePosts maps text, stats, date, media, url and author`() {
        val posts = FlickrParser.parsePosts(photos)

        assertEquals(2, posts.size)
        val first = posts.first()
        assertEquals("55203439643", first.id)
        assertEquals("Synthetic Photo\n\nA description", first.text)
        assertEquals(1797000000L, first.publishedAt?.epochSecond)
        assertEquals(56, first.statistics.likes)
        assertEquals(7, first.statistics.comments)
        assertEquals(1234, first.statistics.views)
        val image = first.media.single() as Image
        assertEquals("https://live.staticflickr.com/65535/55203439643_abc_b.jpg", image.url)
        assertEquals(1024.0 / 683.0, image.aspectRatio!!, 0.001)
        assertEquals("https://www.flickr.com/photos/24662369@N07/55203439643/", first.url)
        assertEquals("24662369@N07", first.author?.nick)
    }

    @Test
    fun `parsePosts falls back to a smaller size and trims empty descriptions`() {
        val second = FlickrParser.parsePosts(photos)[1]

        assertEquals("No large size", second.text)
        assertEquals("https://live.staticflickr.com/65535/55203439644_def.jpg", second.media.single().url)
    }

    @Test
    fun `parsePosts of a failed response is empty`() {
        assertTrue(FlickrParser.parsePosts("""{"stat":"fail","code":100}""".readJsonNodes()).isEmpty())
        assertTrue(FlickrParser.parsePosts(null).isEmpty())
    }

    @Test
    fun `parseUserId reads lookupUser response`() {
        assertEquals("24662369@N07", FlickrParser.parseUserId(fixture("flickr/synthetic-lookup.json").readJsonNodes()))
    }

    @Test
    fun `parsePageInfo maps nick, name, posts, avatar and cover`() {
        val info = FlickrParser.parsePageInfo(person)!!

        assertEquals("nasahqphoto", info.nick)
        assertEquals("NASA HQ PHOTO", info.name)
        assertEquals("NASA Headquarters photos", info.description)
        assertEquals(12345, info.statistics!!.posts)
        assertEquals("https://farm8.staticflickr.com/7372/buddyicons/24662369@N07_r.jpg", info.avatar?.url)
        assertEquals("https://live.staticflickr.com/cover_h.jpg", info.cover?.url)
        assertNull(FlickrParser.parsePageInfo(null))
    }

    @Test
    fun `parseBestSize picks the last size`() {
        val best = FlickrParser.parseBestSize(sizes, Image("https://www.flickr.com/photos/nasahqphoto/55203439643/"))!!

        assertEquals("https://live.staticflickr.com/65535/55203439643_orig_o.jpg", best.url)
        assertEquals(1.5, best.aspectRatio!!, 0.001)
        assertNull(FlickrParser.parseBestSize(null, Image("x")))
    }
}
