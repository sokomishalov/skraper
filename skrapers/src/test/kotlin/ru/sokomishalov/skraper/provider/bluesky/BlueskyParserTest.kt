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
package ru.sokomishalov.skraper.provider.bluesky

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class BlueskyParserTest {

    private val feed = fixture("bluesky/author-feed.json")

    @Test
    fun `parsePosts maps author feed`() {
        val posts = BlueskyParser.parsePosts(feed)

        assertEquals(2, posts.size)
        val first = posts.first()
        assertEquals("3n4dlnvtgi22g", first.id)
        assertTrue(first.text.orEmpty().startsWith("v1.139.1 is live!"))
        assertEquals(Instant.parse("2026-12-10T19:15:57.721Z"), first.publishedAt)
        assertEquals(2018, first.statistics.likes)
        assertEquals(323, first.statistics.reposts)
        assertEquals(138, first.statistics.comments)
        assertEquals("https://bsky.app/profile/bsky.app/post/3n4dlnvtgi22g", first.url)
        assertEquals("bsky.app", first.author?.nick)
        assertEquals("Bluesky", first.author?.name)
        assertEquals("https://bsky.app/profile/bsky.app", first.author?.url)
        assertNotNull(first.author?.avatar)
    }

    @Test
    fun `parsePosts maps video to hls playlist`() {
        val video = BlueskyParser.parsePosts(feed).first().media.single() as Video

        assertTrue(video.url.endsWith("/playlist.m3u8"))
        assertTrue(video.thumbnail!!.url.endsWith("/thumbnail.jpg"))
        assertEquals(1080.0 / 1620.0, video.aspectRatio!!, 0.001)
    }

    @Test
    fun `parsePosts maps images and skips quotes`() {
        val posts = BlueskyParser.parsePosts(feed.replace("app.bsky.feed.defs#reasonRepost", "x"))
        val images = posts.first { it.id == "3n46h5zlywc2y" }.media
        assertEquals(1, images.size)
        assertTrue((images.single() as Image).url.contains("feed_fullsize"))
        assertEquals(1.0, (images.single() as Image).aspectRatio!!, 0.001)
        assertTrue(posts.first { it.id == "3n46ds64z7k2a" }.media.isEmpty())
        assertTrue(posts.first { it.id == "3n4b6uxgjns2q" }.media.isEmpty())
    }

    @Test
    fun `parsePosts skips reposts`() {
        val posts = BlueskyParser.parsePosts(feed)

        assertEquals(2, posts.size)
        assertEquals(posts.size, posts.map { it.id }.toSet().size)
        assertTrue(posts.all { it.author?.nick == "bsky.app" })
    }

    @Test
    fun `parseCursor reads next page cursor`() {
        assertEquals("2026-11-05T16:58:31.175Z", BlueskyParser.parseCursor(feed))
        assertNull(BlueskyParser.parseCursor("""{"feed":[]}"""))
    }

    @Test
    fun `parsePosts maps search results`() {
        val json = fixture("bluesky/search-posts.json")
        val posts = BlueskyParser.parsePosts(json)

        assertEquals(5, posts.size)
        assertTrue(posts.first().text.orEmpty().startsWith("Kotlin/Wasm is Stable"))
        assertTrue(posts.first().url.orEmpty().startsWith("https://bsky.app/profile/"))
        assertNotNull(BlueskyParser.parseCursor(json))
    }

    @Test
    fun `parsePageInfo reads profile`() {
        val info = BlueskyParser.parsePageInfo(fixture("bluesky/profile.json"))!!

        assertEquals("bsky.app", info.nick)
        assertEquals("Bluesky", info.name)
        assertEquals("https://bsky.app/profile/bsky.app", info.url)
        assertNotNull(info.description)
        assertNotNull(info.avatar)
        assertNotNull(info.statistics?.followers)
        assertNotNull(info.statistics?.posts)
    }

    @Test
    fun `supports bsky hosts only`() {
        val skraper = BlueskySkraper()
        assertTrue(skraper.supports("https://bsky.app/profile/bsky.app"))
        assertTrue(skraper.supports("https://www.bsky.app/profile/x"))
        assertTrue(skraper.supports("https://BSKY.app/profile/x"))
        assertTrue(!skraper.supports("https://api.bsky.app/xrpc/x"))
        assertTrue(!skraper.supports("https://notbsky.app/profile/x"))
        assertTrue(!skraper.supports("https://example.com/profile/x"))
    }
}
