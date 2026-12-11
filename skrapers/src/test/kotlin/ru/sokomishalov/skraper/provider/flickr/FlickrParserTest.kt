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
 * Fixtures are real `api.flickr.com/services/rest` responses captured with curl (`hermes=1&hermesClient=1`, site key
 * discovered from the page), trimmed with `per_page=3`; `explore-site-key.html` holds the script lines of
 * `/explore` that carry the site key.
 */
class FlickrParserTest {

    private val photos = fixture("flickr/user-photos.json").readJsonNodes()
    private val tagPhotos = fixture("flickr/tag-photos.json").readJsonNodes()
    private val person = fixture("flickr/person.json").readJsonNodes()
    private val sizes = fixture("flickr/sizes.json").readJsonNodes()

    @Test
    fun `parsePosts maps text, stats, date, media, url and author`() {
        val posts = FlickrParser.parsePosts(photos)

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("55698239773", first.id)
        assertTrue(first.text!!.startsWith("Artemis III Crew Discussion at Italian Space Day 2026"))
        assertTrue("Photo Credit: (NASA/Bill Ingalls)" in first.text!!)
        assertEquals(1796775682L, first.publishedAt?.epochSecond)
        assertEquals(1, first.statistics.likes)
        assertEquals(0, first.statistics.comments)
        assertEquals(3138, first.statistics.views)
        val image = first.media.single() as Image
        assertEquals("https://live.staticflickr.com/65535/55698239773_407912977f_b.jpg", image.url)
        assertEquals(1024.0 / 633.0, image.aspectRatio!!, 0.001)
        assertEquals("https://www.flickr.com/photos/35067687@N04/55698239773/", first.url)
        assertEquals("35067687@N04", first.author?.nick)
    }

    @Test
    fun `parsePosts maps a tag search and trims empty descriptions`() {
        val posts = FlickrParser.parsePosts(tagPhotos)

        assertEquals(3, posts.size)
        assertEquals("IMG_2106\n\nI love this old barn.", posts.first().text)
        assertTrue(posts.all { (it.media.single() as Image).url.startsWith("https://live.staticflickr.com/") })
    }

    @Test
    fun `parsePosts of a failed response is empty`() {
        assertTrue(FlickrParser.parsePosts("""{"stat":"fail","code":100}""".readJsonNodes()).isEmpty())
        assertTrue(FlickrParser.parsePosts(null).isEmpty())
    }

    @Test
    fun `parseUserId reads lookupUser response`() {
        assertEquals("35067687@N04", FlickrParser.parseUserId(fixture("flickr/lookup.json").readJsonNodes()))
    }

    @Test
    fun `parsePageInfo maps nick, name, posts, avatar and cover`() {
        val info = FlickrParser.parsePageInfo(person)!!

        assertEquals("nasahqphoto", info.nick)
        assertEquals("NASA HQ PHOTO", info.name) // realname is empty -> username
        assertTrue(info.description!!.startsWith("NASA Headquarters"))
        assertEquals(33552, info.statistics!!.posts)
        assertEquals("https://farm3.staticflickr.com/2852/buddyicons/35067687@N04_r.jpg", info.avatar?.url)
        assertTrue(info.cover!!.url.startsWith("https://farm66.staticflickr.com/65535/coverphoto/35067687@N04_h.jpg"))
        assertNull(FlickrParser.parsePageInfo(null))
    }

    @Test
    fun `parseBestSize picks the largest size anonymous clients can download`() {
        val best = FlickrParser.parseBestSize(sizes, Image("https://www.flickr.com/photos/nasahqphoto/55203439643/"))!!

        // "Large 1600" and above answer HTTP 429 to anonymous clients, so "Large" (1024) is the best
        assertTrue(best.url.endsWith("_b.jpg"), best.url)
        assertEquals(1024.0 / 682.0, best.aspectRatio!!, 0.01)
        assertNull(FlickrParser.parseBestSize(null, Image("x")))
    }

    @Test
    fun `parseSiteKey reads the key from page script`() {
        assertEquals("0123456789abcdef0123456789abcdef", FlickrParser.parseSiteKey(fixture("flickr/explore-site-key.html")))
        assertNull(FlickrParser.parseSiteKey("<html>no key</html>"))
        assertNull(FlickrParser.parseSiteKey(null))
    }

    @Test
    fun `isInvalidKey detects the invalid api key error only`() {
        assertTrue(FlickrParser.isInvalidKey("""{"stat":"fail","code":100,"message":"Invalid API Key (Key not found)"}""".readJsonNodes()))
        assertFalse(FlickrParser.isInvalidKey("""{"stat":"fail","code":1,"message":"User not found"}""".readJsonNodes()))
        assertFalse(FlickrParser.isInvalidKey(photos))
    }
}
