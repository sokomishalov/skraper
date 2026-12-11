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
package ru.sokomishalov.skraper.provider.mastodon

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class MastodonParserTest {

    private val statuses = fixture("mastodon/statuses.json")
    private val tag = fixture("mastodon/tag.json")

    @Test
    fun `parsePosts skips reblogs and keeps own statuses`() {
        val posts = MastodonParser.parsePosts(statuses)

        assertEquals(1, posts.size)
        assertEquals("117759386030032696", posts.single().id)
        assertEquals(Instant.parse("2026-12-10T01:20:31.588Z"), posts.single().publishedAt)
        assertTrue(posts.single().url.orEmpty().endsWith("/117759386030032696"))
        assertEquals("Gargron", posts.single().author?.nick)
    }

    @Test
    fun `parsePosts maps tag timeline`() {
        val posts = MastodonParser.parsePosts(tag)

        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("117768529940015572", first.id)
        assertFalse(first.text.orEmpty().contains("<"))
        assertEquals(Instant.parse("2026-12-11T16:05:55.000Z"), first.publishedAt)
        assertNotNull(first.statistics.likes)
        assertNotNull(first.statistics.reposts)
        assertNotNull(first.statistics.comments)
        assertNotNull(first.author?.name)
        assertNotNull(first.url)
    }

    @Test
    fun `parsePosts converts html to text`() {
        val post = MastodonParser.parsePosts(tag).first { it.id == "117768478680775985" }

        assertTrue(post.text.orEmpty().startsWith("Kotlin/Wasm is Stable!"))
        assertTrue(post.text.orEmpty().contains("\n"))
    }

    @Test
    fun `parsePosts maps image attachment`() {
        val image = MastodonParser.parsePosts(tag).first { it.id == "117768478680775985" }.media.single() as Image

        assertTrue(image.url.endsWith("/original/bac8fb55939d0db4.png"))
        assertEquals(1.7777, image.aspectRatio!!, 0.001)
    }

    @Test
    fun `parsePosts maps video gifv and audio attachments`() {
        val json = """[{"id":"1","content":"<p>x</p>","created_at":"2026-01-01T00:00:00.000Z","url":"https://h/@u/1",
            "account":{"acct":"u","display_name":"U","url":"https://h/@u"},
            "media_attachments":[
              {"type":"video","url":"https://h/v.mp4","preview_url":"https://h/v.png","meta":{"original":{"aspect":1.5,"duration":12.5}}},
              {"type":"gifv","url":"https://h/g.mp4","preview_url":"https://h/g.png"},
              {"type":"audio","url":"https://h/a.mp3","meta":{"original":{"duration":3.0}}},
              {"type":"unknown","url":"https://h/u.bin"}]}]"""
        val media = MastodonParser.parsePosts(json).single().media

        assertEquals(3, media.size)
        val video = media[0] as Video
        assertEquals("https://h/v.mp4", video.url)
        assertEquals("https://h/v.png", video.thumbnail?.url)
        assertEquals(1.5, video.aspectRatio!!, 0.001)
        assertEquals(12_500L, video.duration?.toMillis())
        assertTrue(media[1] is Video)
        assertEquals("https://h/a.mp3", (media[2] as Audio).url)
    }

    @Test
    fun `parseLastId returns the id of the last raw status even for reblogs`() {
        assertEquals("117759037814634007", MastodonParser.parseLastId(statuses))
        assertNull(MastodonParser.parseLastId("[]"))
        assertNull(MastodonParser.parseLastId("not json"))
    }

    @Test
    fun `parseAccountId and parsePageInfo map the lookup`() {
        val lookup = fixture("mastodon/lookup.json")

        assertEquals("1", MastodonParser.parseAccountId(lookup))
        val info = MastodonParser.parsePageInfo(lookup)!!
        assertEquals("Gargron", info.nick)
        assertEquals("Eugen Rochko", info.name)
        assertTrue(info.description.orEmpty().startsWith("Executive Strategy & Product Advisor"))
        assertNotNull(info.statistics!!.followers)
        assertNotNull(info.statistics!!.following)
        assertNotNull(info.statistics!!.posts)
        assertNotNull(info.avatar)
        assertNotNull(info.cover)
        assertEquals("https://mastodon.social/@Gargron", info.url)
    }

    @Test
    fun `isInstance accepts instance document only`() {
        assertTrue(MastodonParser.isInstance(fixture("mastodon/instance.json")))
        assertFalse(MastodonParser.isInstance("<html></html>"))
        assertFalse(MastodonParser.isInstance("""{"error":"not found"}"""))
    }

    @Test
    fun `parsers tolerate garbage`() {
        assertTrue(MastodonParser.parsePosts("<html>").isEmpty())
        assertNull(MastodonParser.parsePageInfo("<html>"))
        assertNull(MastodonParser.parseAccountId("{}"))
    }
}
