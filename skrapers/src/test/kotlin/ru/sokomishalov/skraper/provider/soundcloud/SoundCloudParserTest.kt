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
package ru.sokomishalov.skraper.provider.soundcloud

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Audio
import java.time.Duration
import java.time.Instant

class SoundCloudParserTest {

    @Test
    fun `parseTracks maps tracks`() {
        val posts = SoundCloudParser.parseTracks(fixture("soundcloud/flume-tracks.json"))

        assertEquals(3, posts.size)
        val first = posts.first()
        assertEquals("2119863225", first.id)
        assertEquals("All Of The Worlds", first.text)
        assertEquals(Instant.parse("2025-06-26T13:01:21Z"), first.publishedAt)
        assertEquals("https://soundcloud.com/flume/all-of-the-worlds", first.url)
        assertEquals(38398, first.statistics.views)
        assertEquals(1155, first.statistics.likes)
        assertEquals(91, first.statistics.reposts)
        assertEquals(23, first.statistics.comments)
        assertEquals("flume", first.author?.nick)
        assertEquals("Flume", first.author?.name)
        assertEquals("https://soundcloud.com/flume", first.author?.url)
        assertEquals(Audio("https://soundcloud.com/flume/all-of-the-worlds", Duration.ofMillis(30000)), first.media.single())
    }

    @Test
    fun `parseNextHref reads linked partitioning link`() {
        assertTrue(SoundCloudParser.parseNextHref(fixture("soundcloud/flume-tracks.json")).orEmpty().contains("/users/2976616/tracks?offset="))
        assertNull(SoundCloudParser.parseNextHref("""{"collection":[],"next_href":null}"""))
    }

    @Test
    fun `parseUser reads profile`() {
        val json = fixture("soundcloud/flume-user.json")
        val info = SoundCloudParser.parseUser(json)!!

        assertEquals(2976616L, SoundCloudParser.parseUserId(json))
        assertEquals("flume", info.nick)
        assertEquals("Flume", info.name)
        assertEquals("Management: flume@threesixzero.com", info.description)
        assertEquals(2229350, info.statistics?.followers)
        assertEquals(202, info.statistics?.following)
        assertEquals(412, info.statistics?.posts)
        assertEquals("https://soundcloud.com/flume", info.url)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://i1.sndcdn.com/avatars-"))
    }

    @Test
    fun `parseUser is null for a track resolve result`() {
        val track = """{"kind":"track","id":1,"permalink":"x"}"""

        assertNull(SoundCloudParser.parseUser(track))
        assertNull(SoundCloudParser.parseUserId(track))
    }

    @Test
    fun `parseStreamSource prefers progressive over hls`() {
        val track = """{"track_authorization":"AUTH","media":{"transcodings":[
            {"url":"https://api-v2.soundcloud.com/media/a/hls","format":{"protocol":"hls"}},
            {"url":"https://api-v2.soundcloud.com/media/a/progressive","format":{"protocol":"progressive"}}]}}"""

        val source = SoundCloudParser.parseStreamSource(track)!!

        assertEquals("https://api-v2.soundcloud.com/media/a/progressive", source.transcodingUrl)
        assertEquals("AUTH", source.trackAuthorization)
    }

    @Test
    fun `parseStreamSource falls back to hls`() {
        val track = """{"track_authorization":"AUTH","media":{"transcodings":[
            {"url":"https://api-v2.soundcloud.com/media/a/hls","format":{"protocol":"hls"}},
            {"url":"https://api-v2.soundcloud.com/media/a/ctr","format":{"protocol":"encrypted-hls"}}]}}"""

        assertEquals("https://api-v2.soundcloud.com/media/a/hls", SoundCloudParser.parseStreamSource(track)?.transcodingUrl)
        assertNull(SoundCloudParser.parseStreamSource("""{"media":{"transcodings":[]}}"""))
    }

    @Test
    fun `parseStreamUrl reads the media url`() {
        assertTrue(SoundCloudParser.parseStreamUrl(fixture("soundcloud/flume-stream.json")).orEmpty().contains(".mp3"))
        assertNull(SoundCloudParser.parseStreamUrl("""{"error":"x"}"""))
    }

    @Test
    fun `clientId and script urls are discovered from the web app`() {
        val html = """<script crossorigin src="https://a-v2.sndcdn.com/assets/0-aaaa1111.js"></script><script crossorigin src="https://a-v2.sndcdn.com/assets/55-bbbb2222.js"></script><script src="https://example.com/x.js"></script>"""

        assertEquals(listOf("https://a-v2.sndcdn.com/assets/0-aaaa1111.js", "https://a-v2.sndcdn.com/assets/55-bbbb2222.js"), SoundCloudParser.parseScriptUrls(html))
        assertEquals("AAAAAAAABBBBBBBBCCCCCCCCDDDDDDDD", SoundCloudParser.parseClientId("x,client_id:\"AAAAAAAABBBBBBBBCCCCCCCCDDDDDDDD\",y"))
        assertNull(SoundCloudParser.parseClientId("client_id:\"short\""))
    }

    @Test
    fun `profile url handles paths and urls`() {
        assertEquals("https://soundcloud.com/flume", SoundCloudParser.profileUrl("/flume"))
        assertEquals("https://soundcloud.com/flume", SoundCloudParser.profileUrl("flume/tracks"))
        assertEquals("https://soundcloud.com/flume", SoundCloudParser.profileUrl("https://soundcloud.com/flume/all-of-the-worlds?in=x"))
    }
}
