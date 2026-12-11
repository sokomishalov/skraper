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
package ru.sokomishalov.skraper.provider.instagram

import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.AbstractSkraperTest

/**
 * @author sokomishalov
 */
class InstagramSkraperTest : AbstractSkraperTest() {
    override val skraper = InstagramSkraper(client = client)
    private val username: String = "instagram"
    private val tag: String = "photography"

    @Test
    @Disabled("Instagram serves no anonymous post listing: i.instagram.com and www.instagram.com /api/v1/users/web_profile_info answer HTTP 404, /api/v1/feed/user HTTP 404, /graphql/query HTTP 401, the profile page is an empty login-walled shell (only the og tags reach crawlers)")
    fun `Check user posts`() {
        assertPosts { skraper.getUserPosts(username = username) }
    }

    @Test
    @Disabled("Instagram tag endpoint requires session authentication")
    fun `Check tag posts`() {
        assertPosts { skraper.getTagPosts(tag = tag) }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo { skraper.getUserInfo(username = username) }
    }

    @Test
    @Disabled("Instagram tag endpoint requires session authentication")
    fun `Check tag info`() {
        assertPageInfo { skraper.getTagInfo(tag = tag) }
    }

    @Test
    fun `Check media resolving`() {
        assertMediaResolved(Video("https://www.instagram.com/p/B-flad2F5o7/"))
        assertMediaResolved(Image("https://www.instagram.com/p/B-gwQJelNjs/"))
    }

    @Test
    fun `Check media downloading`() {
        assertMediaDownloaded(Video("https://www.instagram.com/p/B-flad2F5o7/"))
    }
}