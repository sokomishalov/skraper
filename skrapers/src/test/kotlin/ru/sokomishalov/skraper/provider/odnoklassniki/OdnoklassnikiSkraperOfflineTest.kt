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
package ru.sokomishalov.skraper.provider.odnoklassniki

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video

class OdnoklassnikiSkraperOfflineTest {

    private class RecordingClient : SkraperClient {
        val requests = mutableListOf<String>()

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request.url
            error("unexpected request: ${request.url}")
        }
    }

    @Test
    fun `resolve returns cdn media of other hosts unchanged without requests`() = runBlocking {
        val client = RecordingClient()
        val skraper = OdnoklassnikiSkraper(client)
        val video = Video("https://vd123.mycdn.me/?expires=1&id=2")
        val image = Image("https://i.mycdn.me/i?r=abc")

        assertEquals(video, skraper.resolve(video))
        assertEquals(image, skraper.resolve(image))
        assertTrue(client.requests.isEmpty(), client.requests.toString())
    }
}
