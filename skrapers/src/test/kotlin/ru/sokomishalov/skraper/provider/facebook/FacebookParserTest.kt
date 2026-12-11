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
package ru.sokomishalov.skraper.provider.facebook

import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FacebookParserTest {

    private val html = fixture("facebook/page-nasa.html")

    @Test
    fun `parses latest post from logged-out page html`() {
        val posts = FacebookParser.parsePosts(html)

        assertEquals(1, posts.size)
        val post = posts.single()
        assertEquals("1714776256684410", post.id)
        assertTrue(post.text.orEmpty().startsWith("Get ready for a show! 🌠"))
        assertTrue(post.text.orEmpty().contains("https://go.nasa.gov/3XicucR"))
        assertEquals(Instant.ofEpochSecond(1796923128), post.publishedAt)
        assertEquals(19420, post.statistics.likes)
        assertEquals(279, post.statistics.comments)
        assertEquals(1905, post.statistics.reposts)
        assertEquals("https://www.facebook.com/NASA/posts/pfbid02koZo4aeYXbaa13aQz12t2Z7raFoB8p23G3GunwfYvQv25BwkYm3vSgsDwW3BGmdWl", post.url)
        assertEquals("NASA - National Aeronautics and Space Administration", post.author?.name)
        val image = post.media.single() as Image
        assertTrue(image.url.startsWith("https://scontent.fna.fbcdn.net/"))
    }

    @Test
    fun `dedupes posts by id`() {
        assertEquals(1, FacebookParser.parsePosts(html + html).size)
    }

    @Test
    fun `returns no posts for a login wall`() {
        assertTrue(FacebookParser.parsePosts("<html><body>Log in to Facebook</body></html>").isEmpty())
    }

    @Test
    fun `parses page info from og tags and followers`() {
        val info = assertNotNull(FacebookParser.parsePageInfo(html))

        assertEquals("NASA", info.nick)
        assertEquals("NASA - National Aeronautics and Space Administration", info.name)
        assertEquals("Explore the universe and discover our home planet.\nThere's space for everybody. ✨", info.description)
        assertEquals(28_739_561, info.statistics?.followers)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://scontent.fna.fbcdn.net/"))
        assertEquals("https://www.facebook.com/NASA", info.url)
    }

    @Test
    fun `page info is null without og tags`() {
        assertNull(FacebookParser.parsePageInfo("<html><head></head><body></body></html>"))
    }
}
