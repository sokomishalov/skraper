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
package ru.sokomishalov.skraper.provider.hackernews

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import kotlin.test.assertNotNull

class HackerNewsSkraperTest : AbstractSkraperTest() {
    override val skraper = HackerNewsSkraper(client = client)

    @Test
    fun `Check top posts`() {
        assertPosts { (this as HackerNewsSkraper).getTopPosts() }
    }

    @Test
    fun `Check new posts`() {
        assertPosts { (this as HackerNewsSkraper).getNewPosts() }
    }

    @Test
    fun `Check ask posts`() {
        assertPosts { (this as HackerNewsSkraper).getAskPosts() }
    }

    @Test
    fun `Check show posts`() {
        assertPosts { (this as HackerNewsSkraper).getShowPosts() }
    }

    @Test
    fun `Check user posts`() {
        assertPosts { (this as HackerNewsSkraper).getUserPosts("pg") }
    }

    @Test
    fun `Check user info`() = runBlocking {
        // Hacker News users have no avatar, so assertPageInfo (which requires one) does not apply
        val info = HackerNewsSkraper(client = client).getUserInfo("pg")

        assertNotNull(info, "Page info cannot be null")
        assertEquals("pg", info.nick)
    }

    @Test
    fun `URL with query reaches provider`() = runBlocking {
        val post = Skrapers.getPosts("https://news.ycombinator.com/submitted?id=pg").first()

        assertEquals("pg", post.author?.nick)
    }
}
