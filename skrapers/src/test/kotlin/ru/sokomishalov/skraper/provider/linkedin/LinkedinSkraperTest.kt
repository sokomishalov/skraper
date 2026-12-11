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
package ru.sokomishalov.skraper.provider.linkedin

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import kotlin.test.assertNotNull

class LinkedinSkraperTest : AbstractSkraperTest() {
    override val skraper = LinkedinSkraper(client = client)

    @Test
    fun `Check company posts`() {
        assertPosts { (this as LinkedinSkraper).getCompanyPosts("microsoft") }
    }

    @Test
    fun `Check company info`() = runBlocking {
        val info = LinkedinSkraper(client = client).getCompanyInfo("microsoft")

        assertNotNull(info, "Page info cannot be null")
        assertEquals("microsoft", info.nick)
    }

    @Test
    fun `Check user articles`() {
        assertPosts { (this as LinkedinSkraper).getUserArticles("williamhgates") }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo { (this as LinkedinSkraper).getUserInfo("williamhgates") }
    }
}
