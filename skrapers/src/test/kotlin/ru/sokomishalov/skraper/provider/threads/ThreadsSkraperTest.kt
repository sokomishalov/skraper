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
package ru.sokomishalov.skraper.provider.threads

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.provider.AbstractSkraperTest
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ThreadsSkraperTest : AbstractSkraperTest() {
    override val skraper = ThreadsSkraper(client = client)

    @Test
    fun `Check user posts`() {
        assertPosts { (this as ThreadsSkraper).getUserPosts("zuck") }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo { (this as ThreadsSkraper).getUserInfo("zuck") }
    }

    @Test
    fun `Check user info statistics`() = runBlocking {
        val info = ThreadsSkraper(client = client).getUserInfo("zuck")

        assertNotNull(info)
        assertTrue((info.statistics?.followers ?: 0) > 0)
    }
}
