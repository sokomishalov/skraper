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
package ru.sokomishalov.skraper.provider.substack

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import kotlin.test.assertNotNull

class SubstackSkraperTest : AbstractSkraperTest() {
    override val skraper = SubstackSkraper(client = client)

    @Test
    fun `Check publication posts`() {
        assertPosts { (this as SubstackSkraper).getPublicationPosts("platformer") }
    }

    @Test
    fun `Check custom domain posts`() {
        // custom domains cannot be detected by host: the extension takes the full url
        assertPosts { (this as SubstackSkraper).getPublicationPosts("https://www.astralcodexten.com") }
    }

    @Test
    fun `Check publication info`() = runBlocking {
        val info = SubstackSkraper(client = client).getPublicationInfo("platformer")

        assertNotNull(info, "Page info cannot be null")
        assertEquals("Platformer", info.name)
        assertNotNull(info.avatar)
        Unit
    }

    @Test
    fun `Check user info`() = runBlocking {
        val info = SubstackSkraper(client = client).getUserInfo("platformer")

        assertNotNull(info, "Page info cannot be null")
        assertEquals("platformer", info.nick)
    }
}
