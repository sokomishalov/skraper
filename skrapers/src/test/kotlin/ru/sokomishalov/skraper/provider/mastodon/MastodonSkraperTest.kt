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
package ru.sokomishalov.skraper.provider.mastodon

import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.provider.AbstractSkraperTest

class MastodonSkraperTest : AbstractSkraperTest() {
    override val skraper = MastodonSkraper(client = client)

    @Test
    fun `Check user posts`() {
        assertPosts { (this as MastodonSkraper).getUserPosts("Gargron") }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo { (this as MastodonSkraper).getUserInfo("Gargron") }
    }

    @Test
    fun `Check tag posts`() {
        assertPosts { (this as MastodonSkraper).getTagPosts("kotlin") }
    }

    @Test
    fun `Check other instance`() {
        assertPosts { Skrapers.getPosts("https://hachyderm.io/@hachyderm") }
    }
}
