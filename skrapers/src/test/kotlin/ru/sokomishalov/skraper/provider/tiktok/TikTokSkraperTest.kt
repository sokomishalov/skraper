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
package ru.sokomishalov.skraper.provider.tiktok

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.okhttp.OkHttpSkraperClient
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TikTokSkraperTest : AbstractSkraperTest() {
    override val client: SkraperClient = OkHttpSkraperClient()
    override val skraper = TikTokSkraper(client = client)
    private val username: String = "nasa"

    @Test
    fun `Check user posts`() {
        assertPosts { skraper.getUserPosts(username = username) }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo{ skraper.getUserInfo(username = username) }
    }

    @Test
    fun `Check media resolving`() = runBlocking {
        val video = firstDirectVideo()
        assertTrue(skraper.supports("https://www.tiktok.com/@nasa"))
        assertEquals(video, skraper.resolve(video), "Direct CDN video must be returned unchanged")
    }

    @Test
    fun `Check media downloading`() = runBlocking {
        assertMediaDownloaded(firstDirectVideo())
    }

    private suspend fun firstDirectVideo(): Video {
        return skraper.getUserPosts(username = username).toList()
            .flatMap { it.media }
            .filterIsInstance<Video>()
            .first { "tiktok.com" !in it.url.substringAfter("://").substringBefore("/") }
    }
}
