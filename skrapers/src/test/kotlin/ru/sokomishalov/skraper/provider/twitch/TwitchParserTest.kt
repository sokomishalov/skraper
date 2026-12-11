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
package ru.sokomishalov.skraper.provider.twitch

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Video
import java.time.Duration

class TwitchParserTest {

    private val user = fixture("twitch/shroud-user.json").readJsonNodes()
    private val game = fixture("twitch/shroud-game.json").readJsonNodes()

    @Test
    fun `parseUserVideos maps videos`() {
        val posts = TwitchParser.parseUserVideos(user)

        assertEquals(5, posts.size)
        val first = posts.first()
        assertTrue(first.id.isNotEmpty())
        assertEquals("https://twitch.tv/videos/${first.id}", first.url)
        assertEquals(first.url, first.media.single().url)
        assertEquals("830968609", first.id)
        assertEquals(Duration.ofSeconds(70070), (first.media.single() as Video).duration)
        assertEquals(7798993, first.statistics.views)
        assertNotNull(first.publishedAt)
        assertEquals("shroud", first.author?.nick)
        assertEquals("https://twitch.tv/shroud", first.author?.url)
    }

    @Test
    fun `parseUserClips maps clips`() {
        val posts = TwitchParser.parseUserClips(user)

        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("3272880457", first.id)
        assertEquals(47579, first.statistics.views)
        assertEquals(Duration.ofSeconds(30), (first.media.single() as Video).duration)
        assertEquals("Putaaaaaaaaaa", first.text)
        assertTrue(first.media.single().url.startsWith("https://clips.twitch.tv/embed?clip="))
        assertTrue(first.url.orEmpty().startsWith("https://www.twitch.tv/shroud/clip/"))
        assertNotNull(first.publishedAt)
    }

    @Test
    fun `parseGameVideos and parseGameClips map game listings without author`() {
        val videos = TwitchParser.parseGameVideos(game)
        val clips = TwitchParser.parseGameClips(game)

        assertEquals(5, videos.size)
        assertEquals(5, clips.size)
        assertNull(videos.first().author)
        assertNull(clips.first().author)
    }

    @Test
    fun `parseUserInfo maps channel fields`() {
        val info = TwitchParser.parseUserInfo(user)!!

        assertEquals("shroud", info.nick)
        assertEquals("shroud", info.name)
        assertEquals(1636, info.statistics?.posts)
        assertTrue(info.avatar!!.url.contains("profile_image-300x300"))
        assertTrue(info.cover!!.url.contains("profile_banner"))
    }

    @Test
    fun `parseGameInfo maps game fields`() {
        val info = TwitchParser.parseGameInfo(game)!!

        assertEquals("Fortnite", info.nick)
        assertEquals("Fortnite", info.name)
        assertEquals(108461157, info.statistics?.followers)
        assertNotNull(info.avatar)
        // the fixture has "coverURL": null
        assertNull(info.cover)
    }

    @Test
    fun `null json yields nothing`() {
        assertTrue(TwitchParser.parseUserVideos(null).isEmpty())
        assertTrue(TwitchParser.parseGameClips(null).isEmpty())
        assertNull(TwitchParser.parseUserInfo(null))
        assertNull(TwitchParser.parseGameInfo(null))
    }

    @Test
    fun `explicit JSON nulls are absent, not the text null`() {
        val info = TwitchParser.parseUserInfo("""{"data":{"user":{"login":"x","displayName":null,"profileImageURL":null,"bannerImageURL":null}}}""".readJsonNodes())!!
        assertEquals("x", info.nick)
        assertNull(info.name)
        assertNull(info.avatar)
        assertNull(info.cover)
        assertNull(TwitchParser.parseGameInfo("""{"data":{"game":null}}""".readJsonNodes()))
    }
}
