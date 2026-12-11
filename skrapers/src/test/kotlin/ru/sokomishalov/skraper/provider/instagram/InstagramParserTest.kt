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
package ru.sokomishalov.skraper.provider.instagram

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

/**
 * Instagram's web_profile_info endpoint currently answers 404 anonymously, so the `synthetic-*.json` fixtures are
 * SYNTHETIC (hand-written, same shape the parser reads). `instagram-profile.html` is a real capture (og tags only) of
 * `https://www.instagram.com/instagram/` fetched with a crawler user agent.
 */
class InstagramParserTest {

    private val user = fixture("instagram/synthetic-user.json").readJsonNodes()
    private val tag = fixture("instagram/synthetic-tag.json").readJsonNodes()

    @Test
    fun `parsePosts maps image post`() {
        val posts = InstagramParser.parsePosts(user, isTag = false)

        assertEquals(2, posts.size)
        val first = posts.first()
        assertEquals("1001", first.id)
        assertEquals("First synthetic caption", first.text)
        assertEquals(120, first.statistics.likes)
        assertEquals(9, first.statistics.comments)
        assertEquals(1700000000L, first.publishedAt?.epochSecond)
        assertEquals("https://instagram.com/p/AAA111", first.url)
        assertEquals("synth_user", first.author?.nick)
        val image = first.media.single() as Image
        assertEquals("https://scontent.cdninstagram.com/p1.jpg", image.url)
        assertEquals(1080.0 / 1350.0, image.aspectRatio!!, 0.0001)
    }

    @Test
    fun `parsePosts maps video post with last thumbnail`() {
        val second = InstagramParser.parsePosts(user, isTag = false)[1]

        assertEquals(777, second.statistics.views)
        val video = second.media.single() as Video
        assertEquals("https://scontent.cdninstagram.com/v2.mp4", video.url)
        assertEquals("https://scontent.cdninstagram.com/t2.jpg", video.thumbnail?.url)
    }

    @Test
    fun `parsePosts maps hashtag edges`() {
        val posts = InstagramParser.parsePosts(tag, isTag = true)

        assertEquals(1, posts.size)
        assertEquals("2001", posts.single().id)
        assertEquals("Tagged caption", posts.single().text)
        assertNull(posts.single().author)
    }

    @Test
    fun `parsePageInfo maps user and hashtag`() {
        val info = InstagramParser.parsePageInfo(user, isTag = false)!!
        assertEquals("synth_user", info.nick)
        assertEquals("Synthetic User", info.name)
        assertEquals("Synthetic bio", info.description)
        assertEquals(2, info.statistics?.posts)
        assertEquals(1500, info.statistics?.followers)
        assertEquals(12, info.statistics?.following)
        assertEquals("https://scontent.cdninstagram.com/hd.jpg", info.avatar?.url)

        val tagInfo = InstagramParser.parsePageInfo(tag, isTag = true)!!
        assertEquals("synthtag", tagInfo.nick)
        assertEquals(55, tagInfo.statistics?.posts)
    }

    @Test
    fun `null or wrong-shaped json yields nothing`() {
        assertTrue(InstagramParser.parsePosts(null, isTag = false).isEmpty())
        assertTrue(InstagramParser.parsePosts(tag, isTag = false).isEmpty())
        assertNull(InstagramParser.parsePageInfo(null, isTag = true))
    }

    @Test
    fun `parseProfilePage maps the og tags a crawler user agent receives`() {
        val info = InstagramParser.parseProfilePage(Jsoup.parse(fixture("instagram/instagram-profile.html")))!!

        assertEquals("instagram", info.nick)
        assertEquals("Instagram", info.name)
        assertEquals(684_000_000, info.statistics?.followers)
        assertEquals(185, info.statistics?.following)
        assertEquals(8674, info.statistics?.posts)
        assertTrue(info.avatar!!.url.startsWith("https://scontent.cdninstagram.com/"))
        assertNull(InstagramParser.parseProfilePage(Jsoup.parse("<html><head></head></html>")))
        assertNull(InstagramParser.parseProfilePage(null))
    }
}
