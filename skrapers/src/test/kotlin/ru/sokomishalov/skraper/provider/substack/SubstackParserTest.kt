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
package ru.sokomishalov.skraper.provider.substack

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Image
import java.time.Instant

class SubstackParserTest {

    @Test
    fun `parseArchive maps posts`() {
        val posts = SubstackParser.parseArchive(fixture("substack/archive.json"))

        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("140602898", first.id)
        assertEquals(
            "Why Platformer is leaving Substack\nWe’ve seen this movie before — and we won’t stick around to watch it play out",
            first.text
        )
        assertEquals(Instant.parse("2024-01-12T01:00:49.665Z"), first.publishedAt)
        assertEquals(732, first.statistics.likes)
        assertEquals(210, first.statistics.reposts)
        assertEquals(59, first.statistics.comments)
        assertEquals("https://platformer.substack.com/p/why-platformer-is-leaving-substack", first.url)
        assertEquals("platformer", first.author?.nick)
        assertEquals("Casey Newton", first.author?.name)
        assertEquals("https://substack.com/@platformer", first.author?.url)
        assertTrue(first.media.single() is Image)
        assertTrue(first.media.single().url.startsWith("https://substackcdn.com/image/fetch/"))
    }

    @Test
    fun `parseArchive maps podcast audio and tolerates missing fields`() {
        val json = """{"posts":[{"id":1,"title":"Ep","post_date":"2024-01-01T00:00:00.000Z","canonical_url":"https://x.substack.com/p/ep","podcast_url":"https://api.substack.com/ep.mp3","cover_image":null},{"title":"no id"}]}"""
        val posts = SubstackParser.parseArchive(json)

        assertEquals(1, posts.size)
        assertEquals(listOf(Audio("https://api.substack.com/ep.mp3")), posts.single().media)
        assertNull(posts.single().author)
    }

    @Test
    fun `parseNextCursor reads cursor`() {
        assertEquals(
            "eyJwb3N0X2RhdGUiOiIyMDI0LTAxLTAzVDAxOjA0OjU5LjI0NDgxOFoifQ==",
            SubstackParser.parseNextCursor(fixture("substack/archive.json"))
        )
        assertNull(SubstackParser.parseNextCursor("""{"posts":[]}"""))
    }

    @Test
    fun `parsePublicationInfo reads rss channel`() {
        val info = SubstackParser.parsePublicationInfo(fixture("substack/feed.xml"))!!

        assertEquals("platformer", info.nick)
        assertEquals("Platformer", info.name)
        assertTrue(info.description.orEmpty().startsWith("News at the intersection"))
        assertEquals("https://platformer.substack.com", info.url)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://substackcdn.com/image/fetch/"))
    }

    @Test
    fun `parseUserInfo reads public profile`() {
        val info = SubstackParser.parseUserInfo(fixture("substack/profile.json"))!!

        assertEquals("platformer", info.nick)
        assertEquals("Casey Newton", info.name)
        assertTrue(info.description.orEmpty().startsWith("Casey Newton is the founder"))
        assertEquals("https://substack.com/@platformer", info.url)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://substack-post-media"))
    }

    @Test
    fun `parsePrimaryPublicationUrl prefers the substack subdomain`() {
        assertEquals("https://platformer.substack.com", SubstackParser.parsePrimaryPublicationUrl(fixture("substack/profile.json")))
    }

    @Test
    fun `url helpers`() {
        assertEquals("platformer", SubstackParser.parseHandle("https://substack.com/@platformer"))
        assertEquals("platformer", SubstackParser.parseHandle("https://substack.com/@platformer/posts"))
        assertNull(SubstackParser.parseHandle("https://platformer.substack.com"))
        assertEquals("https://www.astralcodexten.com", SubstackParser.origin("https://www.astralcodexten.com/p/x?y=1"))
        assertEquals("https://platformer.substack.com", SubstackParser.publicationUrl("platformer"))
        assertEquals("https://www.astralcodexten.com", SubstackParser.publicationUrl("https://www.astralcodexten.com/"))
    }
}
