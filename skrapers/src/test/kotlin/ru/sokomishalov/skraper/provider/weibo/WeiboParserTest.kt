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
package ru.sokomishalov.skraper.provider.weibo

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Instant

class WeiboParserTest {

    private val index = fixture("weibo/get-index.json")
    private val userInfo = fixture("weibo/user-info.json")

    @Test
    fun `parsePosts maps the first getIndex card`() {
        val posts = WeiboParser.parsePosts(index)

        assertEquals(10, posts.size)
        val first = posts.first()
        assertEquals("RufvLvdXZ", first.id)
        assertEquals("https://m.weibo.cn/status/RufvLvdXZ", first.url)
        assertEquals("吸吸氧🍃", first.text?.trim())
        assertEquals(Instant.parse("2026-12-03T09:37:27Z"), first.publishedAt)
        assertEquals(6738551, first.statistics.likes)
        assertEquals(1000000, first.statistics.reposts)
        assertEquals(1000000, first.statistics.comments)
        assertEquals("Dear-迪丽热巴", first.author?.nick)
        assertEquals("https://m.weibo.cn/u/1669879400", first.author?.url)
        assertEquals(6, first.media.size)
        assertTrue(first.media.all { it is Image && it.url.contains("/mw2000/") })
    }

    @Test
    fun `parsePosts maps video posts with stream url and cover`() {
        val video = WeiboParser.parsePosts(index).first { it.id == "RtAMDa3eO" }.media.single() as Video

        assertTrue(video.url.contains(".mp4"))
        assertNotNull(video.thumbnail)
        assertNotNull(video.duration)
    }

    @Test
    fun `parsePosts strips html from text`() {
        assertTrue(WeiboParser.parsePosts(index).none { it.text.orEmpty().contains("<") })
    }

    @Test
    fun `parsePosts is empty for non ok or garbage input`() {
        assertTrue(WeiboParser.parsePosts("""{"ok":-100,"url":"https://passport.weibo.com/sso/signin"}""").isEmpty())
        assertTrue(WeiboParser.parsePosts("<html>login</html>").isEmpty())
    }

    @Test
    fun `isOk only accepts ok equal to one`() {
        assertTrue(WeiboParser.isOk(index))
        assertFalse(WeiboParser.isOk("""{"ok":0}"""))
        assertFalse(WeiboParser.isOk("""{"ok":-100}"""))
        assertFalse(WeiboParser.isOk("<html></html>"))
    }

    @Test
    fun `parseNextSinceId reads cardlistInfo`() {
        assertEquals("42", WeiboParser.parseNextSinceId("""{"ok":1,"data":{"cardlistInfo":{"since_id":42},"cards":[]}}"""))
        assertEquals("5352408760976057", WeiboParser.parseNextSinceId("""{"ok":1,"data":{"cardlistInfo":{"since_id":"5352408760976057"}}}"""))
        assertNull(WeiboParser.parseNextSinceId("""{"ok":1,"data":{"cardlistInfo":{"since_id":null}}}"""))
        assertNull(WeiboParser.parseNextSinceId(index))
    }

    @Test
    fun `parsePageInfo maps userInfo with compact followers`() {
        val info = WeiboParser.parsePageInfo(userInfo)

        assertNotNull(info)
        assertEquals("Dear-迪丽热巴", info!!.nick)
        assertEquals(82593000, info.statistics?.followers)
        assertEquals(294, info.statistics?.following)
        assertEquals(1946, info.statistics?.posts)
        assertTrue(info.description.orEmpty().isNotBlank())
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://"))
        assertNotNull(info.cover)
        assertEquals("https://m.weibo.cn/u/1669879400", info.url)
    }

    @Test
    fun `parseVisitorCookies reads the jsonp body`() {
        val body = """window.visitor_gray_callback && visitor_gray_callback({"retcode":20000000,"msg":"succ","data":{"sub":"SUBVALUE","subp":"SUBPVALUE"}});"""

        assertEquals(mapOf("SUB" to "SUBVALUE", "SUBP" to "SUBPVALUE"), WeiboParser.parseVisitorCookies(body))
        assertNull(WeiboParser.parseVisitorCookies("""visitor_gray_callback({"retcode":100})"""))
    }

    @Test
    fun `parseUid accepts weibo urls and bare ids`() {
        assertEquals("1669879400", WeiboParser.parseUid("/u/1669879400"))
        assertEquals("1669879400", WeiboParser.parseUid("https://m.weibo.cn/u/1669879400?foo=1"))
        assertEquals("1669879400", WeiboParser.parseUid("https://weibo.com/u/1669879400"))
        assertEquals("1669879400", WeiboParser.parseUid("https://weibo.com/1669879400"))
        assertEquals("1669879400", WeiboParser.parseUid("1669879400"))
        assertNull(WeiboParser.parseUid("/hot/search"))
    }
}
