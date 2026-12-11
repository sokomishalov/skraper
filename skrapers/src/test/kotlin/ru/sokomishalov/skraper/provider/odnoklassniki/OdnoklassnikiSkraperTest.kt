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

import org.junit.jupiter.api.Test
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertTrue
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.client.ktor.KtorSkraperClient
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import java.nio.file.Files
import java.time.Duration

class OdnoklassnikiSkraperTest : AbstractSkraperTest() {
    override val skraper = OdnoklassnikiSkraper(client = client)
    private val community: String = "milota"

    @Test
    fun `Check community posts`() {
        assertPosts { skraper.getCommunityPosts(community = community) }
    }

    @Test
    fun `Check community page info`() {
        assertPageInfo { skraper.getCommunityInfo(community = community) }
    }

    @Test
    fun `Check media resolving`() {
        assertMediaResolved(Video("https://ok.ru/video/3944589167241"))
        assertMediaResolved(Image("https://ok.ru/group/52234248454281/album/52234845225097/937540255625"))
    }

    @Test
    fun `Check media downloading`() {
        // ok.ru's video CDN throttles anonymous downloads to ~250 KB/s: a full-size mp4 needs more than the default
        // 1 minute, so only this test downloads with a long read timeout (resolved through the shared skraper)
        val slowClient = KtorSkraperClient(SkraperClientConfig(readTimeout = Duration.ofMinutes(10)))
        val dest = Files.createTempFile("skraper", ".mp4").toFile()
        runBlocking {
            val resolved = skraper.resolve(Video("https://ok.ru/video/3944589167241"))
            slowClient.download(HttpRequest(url = resolved.url), dest)
        }
        assertTrue(dest.length() > 0)
    }
}