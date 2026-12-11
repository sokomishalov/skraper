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
package ru.sokomishalov.skraper.provider.facebook

import org.junit.jupiter.api.Disabled
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.AbstractSkraperTest

/**
 * @author sokomishalov
 */
class FacebookSkraperTest : AbstractSkraperTest() {
    override val skraper = FacebookSkraper(client = client)
    private val community: String = "NASA"
    private val username: String = "zuck"

    @Test
    fun `Check page posts`() {
        assertPosts { skraper.getCommunityPosts(community = community) }
    }

    @Test
    fun `Check page info`() {
        assertPageInfo { skraper.getCommunityInfo(community = community) }
    }

    @Test
    fun `Check user posts`() {
        assertPosts { skraper.getUserPosts(username = username) }
    }

    @Test
    fun `Check user info`() {
        assertPageInfo { skraper.getUserInfo(username = username) }
    }

    @Disabled("Observed 2026-12-11: video page returns 200 without og:video under navigation headers, so resolve() returns the media unchanged (assertion: resolved url equals original url)")
    @Test
    fun `Check media resolving`() {
        assertMediaResolved(Video("https://www.facebook.com/UKGuff/videos/216184746137024/"))
    }

    @Disabled("resolve returns the page URL (no og:video), so download would save HTML as .mp4")
    @Test
    fun `Check media downloading`() {
        assertMediaDownloaded(Video("https://www.facebook.com/ShortVideoClips/videos/10153369665000012/"))
    }
}