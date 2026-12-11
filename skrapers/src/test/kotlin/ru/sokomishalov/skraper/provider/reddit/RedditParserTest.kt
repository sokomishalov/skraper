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
package ru.sokomishalov.skraper.provider.reddit

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * Reddit is IP-blocked from the dev machine, so these fixtures are SYNTHETIC (hand-written, same shape
 * the parser reads from reddit.com/r/<sub>.json and /about.json), not captured responses.
 */
class RedditParserTest {

    private val listing = fixture("reddit/synthetic-listing.json").readJsonNodes()

    @Test
    fun `parsePosts maps text, stats, date, url and author`() {
        val posts = RedditParser.parsePosts(listing)

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("synth1", first.id)
        assertEquals("Synthetic text post\nBody of the post", first.text)
        assertEquals(42, first.statistics.likes)
        assertEquals(7, first.statistics.comments)
        assertEquals(1700000000L, first.publishedAt?.epochSecond)
        assertEquals("https://www.reddit.com/r/synthetic/comments/synth1/synthetic_text_post/", first.url)
        assertEquals("synth_author", first.author?.nick)
        assertEquals("https://www.reddit.com/user/synth_author", first.author?.url)
    }

    @Test
    fun `image post exposes unescaped preview image`() {
        val media = RedditParser.parsePosts(listing).first().media

        assertEquals(1, media.size)
        val image = media.single() as Image
        assertEquals("https://preview.redd.it/a.jpg?width=640&auto=webp&s=abc", image.url)
        assertEquals(2.0, image.aspectRatio!!, 0.0001)
    }

    @Test
    fun `video post maps to Video with preview thumbnail`() {
        val video = RedditParser.parsePosts(listing)[1].media.single() as Video

        assertEquals("https://v.redd.it/synthvideo", video.url)
        assertEquals(2.0, video.aspectRatio!!, 0.0001)
        assertNotNull(video.thumbnail)
    }

    @Test
    fun `post without preview has no media`() {
        assertTrue(RedditParser.parsePosts(listing)[2].media.isEmpty())
    }

    @Test
    fun `parseNextCursor reads data after`() {
        assertEquals("t3_synth3", RedditParser.parseNextCursor(listing))
        assertNull(RedditParser.parseNextCursor(null))
    }

    @Test
    fun `parsePageInfo maps subreddit and user about`() {
        val sub = RedditParser.parsePageInfo(fixture("reddit/synthetic-about-subreddit.json").readJsonNodes(), isUser = false)!!
        assertEquals("r/synthetic", sub.nick)
        assertEquals("synthetic", sub.name)
        assertEquals("A synthetic community", sub.description)
        assertEquals("https://styles.redditmedia.com/icon.png", sub.avatar?.url)
        assertEquals("https://styles.redditmedia.com/banner.png", sub.cover?.url)

        val user = RedditParser.parsePageInfo(fixture("reddit/synthetic-about-user.json").readJsonNodes(), isUser = true)!!
        assertEquals("u/synth_author", user.nick)
        assertEquals("https://styles.redditmedia.com/user-icon.png", user.avatar?.url)
        assertEquals("https://styles.redditmedia.com/user-banner.png", user.cover?.url)
    }

    @Test
    fun `null response yields nothing`() {
        assertTrue(RedditParser.parsePosts(null).isEmpty())
        assertNull(RedditParser.parsePageInfo(null, isUser = false))
    }

    @Test
    fun `explicit JSON nulls are absent, not the text null`() {
        val info = RedditParser.parsePageInfo("""{"data":{"display_name":"x","icon_img":null,"banner_background_image":null}}""".readJsonNodes(), isUser = false)!!
        assertNull(info.avatar)
        assertNull(info.cover)
    }
}
