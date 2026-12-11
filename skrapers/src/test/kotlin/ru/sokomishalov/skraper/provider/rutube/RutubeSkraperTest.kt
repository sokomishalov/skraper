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
package ru.sokomishalov.skraper.provider.rutube

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.provider.AbstractSkraperTest

class RutubeSkraperTest : AbstractSkraperTest() {
    override val skraper = RutubeSkraper(client = client)

    @Test
    fun `Check channel posts`() {
        assertPosts { (this as RutubeSkraper).getChannelPosts(CHANNEL_ID) }
    }

    @Test
    fun `Check channel info`() {
        assertPageInfo { (this as RutubeSkraper).getChannelInfo(CHANNEL_ID) }
    }

    @Test
    fun `Check media resolving`() = runBlocking {
        val media = skraper.getPosts("/channel/$CHANNEL_ID/").first().media.first()
        assertMediaResolved(media)
        assertTrue(skraper.resolve(media).url.contains(".m3u8"))
    }

    private companion object {
        const val CHANNEL_ID = "39792510"
    }
}
