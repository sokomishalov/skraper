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

import com.fasterxml.jackson.databind.ObjectMapper
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Image

class SoundCloudSkraperOfflineTest {

    private val oldId = "OLDOLDOLDOLDOLDOLDOLDOLDOLDOLD12"
    private val newId = "NEWNEWNEWNEWNEWNEWNEWNEWNEWNEW12"

    /** Serves the web app (whose bundle carries the `clientIds` one by one) and an api that accepts only [validId]. */
    private class FakeClient(private val clientIds: List<String>, private val validId: String) : SkraperClient {
        val requests = mutableListOf<HttpRequest>()
        private var discoveries = 0

        val discoveryCount get() = discoveries

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request
            val url = request.url
            return when {
                url == "https://soundcloud.com/" -> html("""<script src="https://a-v2.sndcdn.com/assets/55-x.js"></script>""")
                url.startsWith("https://a-v2.sndcdn.com/assets/") -> html("a,client_id:\"${clientIds[minOf(discoveries++, clientIds.size - 1)]}\",b")
                "client_id=$validId" !in url -> HttpResponse(status = 401, body = "{}".toByteArray())
                url.contains("/resolve?") && url.contains("soundcloud.com%2Fflume%2F") -> json(firstTrack())
                url.contains("/resolve?") -> json(fixture("soundcloud/flume-user.json"))
                url.contains("/users/2976616/tracks") && "offset=" in url -> json("""{"collection":[],"next_href":null}""")
                url.contains("/users/2976616/tracks") -> json(fixture("soundcloud/flume-tracks.json"))
                url.contains("/preview/progressive") -> json(fixture("soundcloud/flume-stream.json"))
                else -> HttpResponse(status = 404)
            }
        }

        private fun firstTrack(): String = ObjectMapper().readTree(fixture("soundcloud/flume-tracks.json")).get("collection").get(0).toString()

        private fun html(body: String) = HttpResponse(body = body.toByteArray())
        private fun json(body: String) = HttpResponse(body = body.toByteArray())
    }

    @Test
    fun `supports soundcloud hosts only`() {
        val skraper = SoundCloudSkraper()

        assertTrue(skraper.supports("https://soundcloud.com/flume"))
        assertTrue(skraper.supports("https://www.soundcloud.com/flume/track"))
        assertFalse(skraper.supports("https://evilsoundcloud.com/flume"))
        assertFalse(skraper.supports("https://example.com/soundcloud.com"))
    }

    @Test
    fun `stale client id is rediscovered once after 401`() = runBlocking {
        // the first discovery yields a client id the api already rejects, the second one a valid id
        val client = FakeClient(clientIds = listOf(oldId, newId), validId = newId)

        val info = SoundCloudSkraper(client).getPageInfo("/flume")

        assertEquals("flume", info?.nick)
        assertEquals(2, client.discoveryCount)
        val apiRequests = client.requests.filter { it.url.startsWith("https://api-v2.soundcloud.com/") }
        assertEquals(2, apiRequests.size)
        assertTrue(apiRequests[0].url.contains("client_id=$oldId"))
        assertTrue(apiRequests[1].url.contains("client_id=$newId"))
    }

    @Test
    fun `client id is cached between calls`() = runBlocking {
        val client = FakeClient(clientIds = listOf(newId), validId = newId)
        val skraper = SoundCloudSkraper(client)

        skraper.getPageInfo("/flume")
        skraper.getPageInfo("/flume")

        assertEquals(1, client.discoveryCount)
    }

    @Test
    fun `posts follow next_href with client id and stop when the page is empty`() = runBlocking {
        val client = FakeClient(clientIds = listOf(newId), validId = newId)

        val posts = SoundCloudSkraper(client).getPosts("/flume").toList()

        assertEquals(3, posts.size)
        val tracksRequests = client.requests.filter { "/users/2976616/tracks" in it.url }
        assertEquals(2, tracksRequests.size)
        assertTrue(tracksRequests[0].url.contains("linked_partitioning=1"))
        assertTrue(tracksRequests[1].url.contains("offset=") && tracksRequests[1].url.contains("client_id=$newId"))
    }

    @Test
    fun `resolve returns the progressive stream url`() = runBlocking {
        val client = FakeClient(clientIds = listOf(newId), validId = newId)

        val resolved = SoundCloudSkraper(client).resolve(Audio("https://soundcloud.com/flume/all-of-the-worlds"))

        assertTrue(resolved is Audio)
        assertTrue(resolved.url.startsWith("https://cf-preview-media.sndcdn.com/"))
        val streamRequest = client.requests.single { "/preview/progressive" in it.url }
        assertTrue(streamRequest.url.contains("track_authorization=SCRUBBED_TRACK_AUTHORIZATION"))
    }

    @Test
    fun `resolve returns media unchanged on failure and for images`() = runBlocking {
        val skraper = SoundCloudSkraper(FakeClient(clientIds = listOf(newId), validId = "nothing"))
        val audio = Audio("https://soundcloud.com/flume/x")

        assertEquals(audio, skraper.resolve(audio))
        assertEquals(Image("https://i1.sndcdn.com/a.jpg"), skraper.resolve(Image("https://i1.sndcdn.com/a.jpg")))
    }
}
