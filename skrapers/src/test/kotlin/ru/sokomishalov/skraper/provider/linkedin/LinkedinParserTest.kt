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
package ru.sokomishalov.skraper.provider.linkedin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import java.time.Instant

class LinkedinParserTest {

    @Test
    fun `parsePosts maps company social media postings`() {
        val posts = LinkedinParser.parsePosts(fixture("linkedin/microsoft-company.html"))

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("7533922939524796416", first.id)
        assertEquals("https://www.linkedin.com/posts/microsoft_behind-every-lap-is-a-team-building-toward-activity-7533922939524796416-ey6T", first.url)
        assertTrue(first.text!!.startsWith("Behind every lap is a team"), first.text)
        assertEquals(Instant.parse("2026-12-02T16:00:02.300Z"), first.publishedAt)
        assertEquals(435, first.statistics.likes)
        assertEquals("microsoft", first.author?.nick)
        assertEquals("Microsoft", first.author?.name)
        assertEquals("https://www.linkedin.com/company/microsoft", first.author?.url)
        assertEquals(listOf("7533922939524796416", "7533220808010174464", "7533213299946082306"), posts.map { it.id })
        assertEquals(708, posts.last().statistics.likes)
    }

    @Test
    fun `parsePosts maps profile articles and posts`() {
        val posts = LinkedinParser.parsePosts(fixture("linkedin/williamhgates-profile.html"))

        assertEquals(5, posts.size)
        val article = posts.first()
        assertEquals("open-letter-congress-bill-gates-zyote", article.id)
        assertEquals("https://www.linkedin.com/pulse/open-letter-congress-bill-gates-zyote", article.url)
        assertEquals("An open letter to Congress", article.text)
        assertEquals(Instant.parse("2026-12-04T08:48:07Z"), article.publishedAt)
        assertEquals(5301, article.statistics.likes)
        assertEquals("williamhgates", article.author?.nick)
        assertTrue(article.media.isEmpty())
        val withCover = posts[1]
        assertTrue(withCover.media.single() is Image)
        assertTrue(withCover.media.single().url.contains("article-cover_image"))
        assertEquals("7536531395058266112", posts[3].id)
        assertEquals(838, posts[3].statistics.likes)
    }

    @Test
    fun `parsePosts returns empty for auth wall html`() {
        assertTrue(LinkedinParser.parsePosts("<html><body>Sign in to LinkedIn</body></html>").isEmpty())
    }

    @Test
    fun `parsePageInfo maps company`() {
        val info = LinkedinParser.parsePageInfo(fixture("linkedin/microsoft-company.html"))

        assertNotNull(info)
        assertEquals("microsoft", info!!.nick)
        assertEquals("Microsoft", info.name)
        assertEquals(29_699_487, info.statistics?.followers)
        assertTrue(info.description!!.startsWith("Every company has a mission."), info.description)
        assertTrue(info.avatar!!.url.contains("company-logo_200_200"))
        assertEquals("https://www.linkedin.com/company/microsoft", info.url)
    }

    @Test
    fun `parsePageInfo maps profile`() {
        val info = LinkedinParser.parsePageInfo(fixture("linkedin/williamhgates-profile.html"))

        assertNotNull(info)
        assertEquals("williamhgates", info!!.nick)
        assertEquals("Bill Gates", info.name)
        assertEquals(40_915_843, info.statistics?.followers)
        assertTrue(info.description!!.startsWith("Chair of the Gates Foundation"), info.description)
        assertTrue(info.avatar!!.url.contains("profile-displayphoto"))
    }

    @Test
    fun `parsePageInfo returns null for auth wall html`() {
        assertNull(LinkedinParser.parsePageInfo("<html><body>Sign in to LinkedIn</body></html>"))
    }

    @Test
    fun `parseTarget maps company and profile paths`() {
        assertEquals("company/microsoft", LinkedinParser.parseTarget("https://www.linkedin.com/company/microsoft/?x=1")?.path)
        assertEquals("in/williamhgates", LinkedinParser.parseTarget("/in/williamhgates/")?.path)
        assertNull(LinkedinParser.parseTarget("https://www.linkedin.com/feed/"))
    }

    @Test
    fun `parsePageInfo reads follower count with plus sign`() {
        val html = """<html><head><meta property="og:description" content="Acme | 500+ followers on LinkedIn. Hello."><meta property="og:url" content="https://www.linkedin.com/company/acme">
            <script type="application/ld+json">{"@type":"Organization","name":"Acme","url":"https://www.linkedin.com/company/acme"}</script></head></html>"""

        assertEquals(500, LinkedinParser.parsePageInfo(html)?.statistics?.followers)
    }

    @Test
    fun `parseTarget returns null for unparsable url`() {
        assertNull(LinkedinParser.parseTarget("https://www.linkedin.com/company/micro soft"))
    }
}
