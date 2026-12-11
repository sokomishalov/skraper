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
package ru.sokomishalov.skraper.provider.flickr

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.model.Image
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

class FlickrSkraperOfflineTest {

    /** The api is down and the explore page has no site key; the photo page carries an og:image. */
    private class BrokenApiClient : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = when {
            "api.flickr.com" in request.url -> throw IOException("api unavailable")
            request.url.endsWith("/explore") -> HttpResponse(body = "<html><body>no key</body></html>".toByteArray())
            else -> HttpResponse(body = OG_PAGE.toByteArray())
        }
    }

    private class CancellingClient : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = throw CancellationException("cancelled")
    }

    private val photo = Image("https://www.flickr.com/photos/nasahqphoto/55203439643/")

    @Test
    fun `resolve falls back to the open graph image when the api fails`() = runBlocking {
        val resolved = FlickrSkraper(BrokenApiClient()).resolve(photo)

        assertEquals("https://live.staticflickr.com/65535/55203439643_abc_b.jpg", resolved.url)
    }

    @Test
    fun `resolve propagates cancellation`() {
        assertThrows(CancellationException::class.java) {
            runBlocking { FlickrSkraper(CancellingClient()).resolve(photo) }
        }
    }

    private companion object {
        const val OG_PAGE = """<html><head><meta property="og:image" content="https://live.staticflickr.com/65535/55203439643_abc_b.jpg"></head><body></body></html>"""
    }
}
