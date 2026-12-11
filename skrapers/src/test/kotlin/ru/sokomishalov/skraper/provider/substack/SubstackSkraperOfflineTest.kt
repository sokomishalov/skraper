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

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SubstackSkraperOfflineTest {
    private val skraper = SubstackSkraper()

    @Test
    fun `supports recognises substack hosts and profiles only`() {
        assertTrue(skraper.supports("https://x.substack.com"))
        assertTrue(skraper.supports("https://x.substack.com/p/post"))
        assertTrue(skraper.supports("https://substack.com/@x"))
        assertFalse(skraper.supports("https://evilsubstack.com"))
        assertFalse(skraper.supports("https://substack.com.evil.org/@x"))
        assertFalse(skraper.supports("https://www.astralcodexten.com"))
    }

    @Test
    fun `absolute resolves names, handles and baseUrl`() {
        assertEquals("https://platformer.substack.com", skraper.absolute("platformer"))
        assertEquals("https://www.astralcodexten.com/x", skraper.absolute("https://www.astralcodexten.com/x"))
        assertEquals("https://substack.com/@x", skraper.absolute("@x"))

        val custom = SubstackSkraper(baseUrl = "https://www.astralcodexten.com/")
        assertEquals("https://www.astralcodexten.com/", custom.absolute(""))
        assertEquals("https://www.astralcodexten.com/feed", custom.absolute("/feed"))
        assertEquals("https://substack.com/@x", custom.absolute("@x"))
    }
}
