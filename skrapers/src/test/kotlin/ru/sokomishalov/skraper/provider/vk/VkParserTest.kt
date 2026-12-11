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
package ru.sokomishalov.skraper.provider.vk

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class VkParserTest {

    private val html = fixture("vk/mdk-community.html")

    @Test
    fun `parseWallPage reads the prefetched first page`() {
        val page = VkParser.parseWallPage(html)!!

        assertEquals(10, page.posts.size)
        assertEquals("10", page.nextFrom)
        assertEquals("-10639516", page.ownerId)
    }

    @Test
    fun `parseWallPage maps text, stats, date, photo, url and author`() {
        val first = VkParser.parseWallPage(html)!!.posts.first()

        assertEquals("wall-10639516_72146253", first.id)
        assertEquals("https://vk.com/wall-10639516_72146253", first.url)
        assertEquals(Instant.ofEpochSecond(1773649147), first.publishedAt)
        assertTrue(first.text.orEmpty().startsWith("Псс, парень! Тебе сюда:"), first.text)
        assertEquals(1, first.statistics.likes)
        assertEquals(0, first.statistics.reposts)
        assertEquals(0, first.statistics.comments)
        assertEquals(2314, first.statistics.views)

        val image = first.media.single() as Image
        assertTrue(image.url.endsWith("cs=2000x0"), image.url)
        assertEquals(2000.0 / 1520.0, image.aspectRatio!!, 0.001)

        assertEquals("mdk", first.author?.nick)
        assertEquals("MDK", first.author?.name)
        assertEquals("https://vk.com/mdk", first.author?.url)
        assertNotNull(first.author?.avatar)
    }

    @Test
    fun `parseWallPage keeps counters of a popular post`() {
        val popular = VkParser.parseWallPage(html)!!.posts.last()

        assertEquals(1024, popular.statistics.likes)
        assertEquals(527, popular.statistics.reposts)
        assertEquals(669, popular.statistics.comments)
        assertEquals(198896, popular.statistics.views)
    }

    @Test
    fun `parseWallPage returns null without a wall prefetch`() {
        assertNull(VkParser.parseWallPage("<html><body>no prefetch</body></html>"))
    }

    @Test
    fun `parseWallResponse maps videos to vk video urls`() {
        val response = """
            {"count":5,"next_from":"20","items":[{"id":7,"owner_id":-1,"from_id":-1,"date":1700000000,"text":"clip",
            "attachments":[{"type":"video","video":{"id":456,"owner_id":-1,"duration":65,"width":1280,"height":720,
            "image":[{"url":"https://example.com/s.jpg","width":320,"height":180},{"url":"https://example.com/l.jpg","width":1280,"height":720}]}},
            {"type":"link","link":{"url":"https://example.com"}}]}],
            "groups":[{"id":1,"name":"Group","screen_name":"club1"}],"profiles":[]}
        """.trimIndent().readJsonNodes()!!

        val page = VkParser.parseWallResponse(response, ownerId = "-1")
        val video = page.posts.single().media.single() as Video

        assertEquals("20", page.nextFrom)
        assertEquals("https://vk.com/video-1_456", video.url)
        assertEquals("https://example.com/l.jpg", video.thumbnail?.url)
        assertEquals(65, video.duration?.seconds)
        assertEquals("club1", page.posts.single().author?.nick)
    }

    @Test
    fun `parsePageInfo merges community prefetch entries`() {
        val info = VkParser.parsePageInfo(html)!!

        assertEquals("mdk", info.nick)
        assertEquals("MDK", info.name)
        assertEquals(36389, info.statistics?.followers)
        assertNotNull(info.avatar)
    }

    @Test
    fun `parsePageInfo reads a personal profile from users get`() {
        val user = """
            <script>window.cur = Object.assign(window.cur || {}, {"apiPrefetchCache":[{"method":"users.get","request":{},"version":"5.291",
            "response":[{"id":1,"domain":"durov","first_name":"Pavel","last_name":"Durov","status":"hi","followers_count":10,
            "photo_max":"https://example.com/p.jpg"}],"error":null}]});</script>
        """.trimIndent()

        val info = VkParser.parsePageInfo(user)!!

        assertEquals("durov", info.nick)
        assertEquals("Pavel Durov", info.name)
        assertEquals(10, info.statistics?.followers)
        assertEquals("https://example.com/p.jpg", info.avatar?.url)
    }
}
