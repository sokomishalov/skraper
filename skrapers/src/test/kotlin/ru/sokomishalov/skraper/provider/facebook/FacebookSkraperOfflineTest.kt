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
package ru.sokomishalov.skraper.provider.facebook

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.model.Video

class FacebookSkraperOfflineTest {

    private val client = object : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = HttpResponse(
            headers = mapOf("content-type" to "text/html; charset=utf-8"),
            body = "<html><head><title>Facebook</title></head><body>video page without og tags</body></html>".toByteArray()
        )
    }

    @Test
    fun `resolve returns video unchanged when the page has no og video`() = runBlocking {
        val video = Video("https://www.facebook.com/UKGuff/videos/216184746137024/")

        assertEquals(video, FacebookSkraper(client).resolve(video))
    }
}
