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
package ru.sokomishalov.skraper.internal.net

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HostMatchingTest {

    @Test
    fun `matches the domain itself and its subdomains`() {
        assertTrue("vk.com".hostMatches("vk.com"))
        assertTrue("m.vk.com".hostMatches("vk.com"))
        assertTrue("a.b.vk.com".hostMatches("vk.com"))
        assertTrue("vk.ru".hostMatches("vk.com", "vk.ru"))
    }

    @Test
    fun `rejects lookalike hosts`() {
        assertFalse("ivk.com".hostMatches("vk.com"))
        assertFalse("vk.com.evil.io".hostMatches("vk.com"))
        assertFalse("about.meta.com".hostMatches("t.me"))
        assertFalse("ebook.ru".hostMatches("ok.ru"))
        assertFalse("com".hostMatches("vk.com"))
        assertFalse("".hostMatches("vk.com"))
    }

    @Test
    fun `is case-insensitive and ignores a trailing dot`() {
        assertTrue("M.VK.COM".hostMatches("vk.com"))
        assertTrue("m.vk.com".hostMatches("VK.com"))
        assertTrue("vk.com.".hostMatches("vk.com"))
    }

    @Test
    fun `url variants parse the host and tolerate malformed urls`() {
        assertEquals("www.reddit.com", "https://WWW.Reddit.com/r/memes".urlHostOrNull())
        assertNull("not a url".urlHostOrNull())
        assertNull("file:///tmp/x".urlHostOrNull())
        assertTrue("https://old.reddit.com/r/memes".urlHostMatches("reddit.com"))
        assertFalse("https://notreddit.com/r/memes".urlHostMatches("reddit.com"))
        assertFalse("not a url".urlHostMatches("reddit.com"))
    }
}
