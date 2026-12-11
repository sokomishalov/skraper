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
package ru.sokomishalov.skraper.provider.threads

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class ThreadsParserTest {

    private val op = "BarcelonaProfileThreadsTabRefetchableDirectQuery"

    @Test
    fun `profileUrl normalizes paths and urls`() {
        assertEquals("https://www.threads.com/@zuck", ThreadsParser.profileUrl("/@zuck"))
        assertEquals("https://www.threads.com/@zuck", ThreadsParser.profileUrl("@zuck/"))
        assertEquals("https://www.threads.com/@zuck", ThreadsParser.profileUrl("zuck"))
        assertEquals("https://www.threads.com/@zuck", ThreadsParser.profileUrl("/@zuck/post/Dgps-VkkfXs?x=1"))
        assertEquals("https://www.threads.com/@zuck", ThreadsParser.profileUrl("https://www.threads.net/@zuck"))
    }

    @Test
    fun `shell exposes lsd token user id and bundle urls`() {
        val html = fixture("threads/zuck-shell.html")

        assertEquals("SCRUBBED_LSD_TOKEN", ThreadsParser.parseLsd(html))
        assertEquals("63055343223", ThreadsParser.parseUserId(html))
        val bundles = ThreadsParser.parseBundleUrls(html)
        assertEquals(4, bundles.size)
        assertEquals("https://static.cdninstagram.com/rsrc.php/v4irWm4/yU/l/en_US-j/kDONFedNxBi.js", bundles.first())
        assertTrue(bundles.last().startsWith("https://static.cdninstagram.com/rsrc.php/v4i4Gj4/yK/l/en_US-j/idRgniQpNIoGCCFz6GZw"), bundles.last())
        assertTrue(bundles.none { '\\' in it })
    }

    @Test
    fun `shell without token or id gives nulls`() {
        assertNull(ThreadsParser.parseLsd("<html></html>"))
        assertNull(ThreadsParser.parseUserId("<html></html>"))
        assertTrue(ThreadsParser.parseBundleUrls("<html></html>").isEmpty())
    }

    @Test
    fun `parseUserId takes the user id next to is_self_profile even across nested objects`() {
        assertEquals("42", ThreadsParser.parseUserId("""{"props":{"is_self_profile":false,"tabs":{"a":{"b":1}},"user_id":"42"}}"""))
        assertEquals("43", ThreadsParser.parseUserId("""{"viewer":{"user_id":"1"},"props":{"user_id":"43","x":{},"is_self_profile":false}}"""))
        assertNull(ThreadsParser.parseUserId("""{"props":{"user_id":"44"}}"""))
    }

    @Test
    fun `parseOperation reads doc id and relay provider flags`() {
        val operation = ThreadsParser.parseOperation(fixture("threads/profile-bundle.js"), op)!!

        assertEquals("30107554115601131", operation.docId)
        assertEquals(65, operation.flags.size)
        assertTrue("HasProfileInlineGhostPosts" in operation.flags)
        assertTrue("IsLoggedIn" in operation.flags)
        assertTrue("ShouldShowFediverseM075Features" in operation.flags)
    }

    @Test
    fun `parseOperation does not confuse similarly named operations`() {
        val www = ThreadsParser.parseOperation(fixture("threads/profile-bundle.js"), "BarcelonaProfileThreadsTabRefetchableDirectWWWQuery")!!

        assertEquals("29880060008277650", www.docId)
        // its graphql module is not in the bundle: no flags known
        assertTrue(www.flags.isEmpty())
        assertNull(ThreadsParser.parseOperation(fixture("threads/profile-bundle.js"), "BarcelonaProfileThreadsTab"))
    }

    @Test
    fun `parseFeed maps thread items to posts`() {
        val page = ThreadsParser.parseFeed(fixture("threads/zuck-feed.json"))!!

        assertEquals(5, page.posts.size)
        assertEquals("AQHTroQdyKtXlxEbm1K6ZWX1pXsn6iKqA6SazwWebI-Bs9OW-3N2OxqIs8KrpzVge0R6tq4YQlr79673aQ0zecXShw", page.nextCursor)

        val first = page.posts.first()
        assertEquals("4046963537985271276", first.id)
        assertEquals("Shipped 🚀", first.text)
        assertEquals(Instant.parse("2026-12-07T15:04:30Z"), first.publishedAt)
        assertEquals("https://www.threads.com/@zuck/post/Dgps-VkkfXs", first.url)
        assertEquals(7089, first.statistics.likes)
        assertEquals(691, first.statistics.comments)
        assertEquals(270, first.statistics.reposts)
        assertEquals("zuck", first.author?.nick)
        assertEquals("Mark Zuckerberg", first.author?.name)
        assertEquals("https://www.threads.com/@zuck", first.author?.url)
        assertTrue(first.author?.avatar?.url.orEmpty().startsWith("https://scontent.cdninstagram.com/"))

        val video = first.media.single() as Video
        assertTrue(video.url.startsWith("https://instagram.fjpa12-1.fna.fbcdn.net/o1/v/t16/f2/m84/AQP4Hl03MHl4BlXcOGgXMj9jm_hcCRplG"), video.url)
        assertEquals(1080.0 / 1920.0, video.aspectRatio)
        assertTrue(video.thumbnail?.url.orEmpty().startsWith("https://instagram.fcpv2-2.fna.fbcdn.net/v/t51.71878-15/946721316_"))
    }

    @Test
    fun `parseFeed maps images text-only posts and carousels`() {
        val posts = ThreadsParser.parseFeed(fixture("threads/zuck-feed.json"))!!.posts

        val image = posts[2]
        assertEquals("DgfgliqGxvH", image.url?.substringAfterLast('/'))
        val single = image.media.single() as Image
        assertTrue(single.url.startsWith("https://instagram.fjpa12-1.fna.fbcdn.net/v/t51.82787-15/943536868_"), single.url)
        assertEquals(1080.0 / 1920.0, single.aspectRatio)

        val text = posts[3]
        assertEquals("4035505062717562973", text.id)
        assertTrue(text.text.orEmpty().startsWith("Top things I did today:\n1. Fixed roof"))
        assertTrue(text.media.isEmpty())

        val carousel = posts[4]
        assertEquals(3, carousel.media.size)
        assertTrue(carousel.media[0] is Image)
        assertTrue(carousel.media[0].url.contains("/885671063_"))
        assertEquals(946.0 / 1856.0, (carousel.media[1] as Image).aspectRatio)
        assertTrue(carousel.media[2] is Video)
        assertTrue((carousel.media[2] as Video).thumbnail?.url.orEmpty().contains("/887643420_"))
    }

    @Test
    fun `parseFeed is null without media data and has no cursor on the last page`() {
        assertNull(ThreadsParser.parseFeed("""{"errors":[{"message":"x"}]}"""))
        val last = ThreadsParser.parseFeed("""{"data":{"mediaData":{"edges":[],"page_info":{"end_cursor":"c","has_next_page":false}}}}""")!!
        assertTrue(last.posts.isEmpty())
        assertNull(last.nextCursor)
    }

    @Test
    fun `parseErrors reads graphql error messages`() {
        val errors = ThreadsParser.parseErrors("""{"errors":[{"message":"A server error missing_required_variable_value occured."},{"message":"The GraphQL document with ID 1 was not found."}]}""")

        assertEquals(2, errors.size)
        assertTrue(errors[0].contains("missing_required_variable_value"))
        assertTrue(ThreadsParser.parseErrors(fixture("threads/zuck-feed.json")).isEmpty())
        assertTrue(ThreadsParser.parseErrors("<html>").isEmpty())
    }

    @Test
    fun `parsePageInfo reads open graph profile`() {
        val info = ThreadsParser.parsePageInfo(fixture("threads/zuck-shell.html"))!!

        assertEquals("zuck", info.nick)
        assertEquals("Mark Zuckerberg", info.name)
        assertEquals("Mostly superintelligence and MMA takes.", info.description)
        assertEquals(5_800_000, info.statistics?.followers)
        assertEquals(182, info.statistics?.posts)
        assertEquals("https://www.threads.com/@zuck", info.url)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://scontent.cdninstagram.com/v/t51.82787-19/825322135_"))
    }

    @Test
    fun `parsePageInfo without bio and without profile`() {
        val noBio = """<html><head>
            <meta property="og:title" content="Jane (&#064;jane) &#x2022; Threads, Say more" />
            <meta property="og:description" content="12 Followers &#x2022; 0 Threads &#x2022; See the latest conversations with &#064;jane." />
            </head></html>"""

        val info = ThreadsParser.parsePageInfo(noBio)!!
        assertEquals("jane", info.nick)
        assertNull(info.description)
        assertEquals(12, info.statistics?.followers)
        assertNull(ThreadsParser.parsePageInfo("<html><head><title>Threads</title></head></html>"))
    }

    @Test
    fun `parsePageInfo reads singular counts`() {
        val html = """<html><head>
            <meta property="og:title" content="Solo (&#064;solo) &#x2022; Threads, Say more" />
            <meta property="og:description" content="1 Follower &#x2022; 1 Thread &#x2022; Hi. See the latest conversations with &#064;solo." />
            </head></html>"""

        val info = ThreadsParser.parsePageInfo(html)!!
        assertEquals(1, info.statistics?.followers)
        assertEquals(1, info.statistics?.posts)
        assertEquals("Hi.", info.description)
    }
}
