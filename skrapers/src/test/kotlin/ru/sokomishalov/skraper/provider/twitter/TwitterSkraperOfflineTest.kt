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
package ru.sokomishalov.skraper.provider.twitter

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

class TwitterSkraperOfflineTest {

    private val image = Image("https://x.com/NASA/status/2130037478379663637/photo/1")
    private val video = Video("https://x.com/SpaceX/status/2131390713023897991/video/1")

    private val throwingClient = object : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = throw HttpStatusException(403, request.url)
    }

    /** x.com's error page still carries an og:image (the X logo), which must not be taken for the tweet's media. */
    private val notFoundClient = object : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = HttpResponse(
            status = 404,
            body = """<html><head><meta property="og:image" content="https://abs.twimg.com/rweb/ssr/default/v2/og/image.png"/></head><body>Hmm...this page doesn’t exist.</body></html>""".toByteArray()
        )
    }

    @Test
    fun `resolve returns media unchanged when the client throws`() = runBlocking {
        val skraper = TwitterSkraper(throwingClient)

        assertEquals(image, skraper.resolve(image))
        assertEquals(video, skraper.resolve(video))
    }

    @Test
    fun `resolve returns media unchanged on 404`() = runBlocking {
        val skraper = TwitterSkraper(notFoundClient)

        assertEquals(image, skraper.resolve(image))
        assertEquals(video, skraper.resolve(video))
    }

    @Test
    fun `supports matches X hosts exactly`() {
        val skraper = TwitterSkraper(throwingClient)

        assertTrue(skraper.supports("https://x.com/NASA"))
        assertTrue(skraper.supports("https://mobile.twitter.com/NASA"))
        assertTrue(skraper.supports("https://t.co/i3R23NIXEv"))
        assertFalse(skraper.supports("https://www.dropbox.com/s/abc"))
        assertFalse(skraper.supports("not a url"))
    }
}
