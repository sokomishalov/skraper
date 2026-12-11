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
package ru.sokomishalov.skraper.internal.parse

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class CountsTest {

    @Test
    fun `parseCompactCount table`() {
        assertEquals(345L, "345".parseCompactCount())
        assertEquals(29703597L, "29,703,597".parseCompactCount())
        assertEquals(1200L, "1.2K".parseCompactCount())
        assertEquals(1200L, "1.2k".parseCompactCount())
        assertEquals(7700L, "7.7K".parseCompactCount())
        assertEquals(28000000L, "28M".parseCompactCount())
        assertEquals(28000000L, "28m".parseCompactCount())
        assertEquals(82592000L, "8259.2万".parseCompactCount())
        assertEquals(120000000L, "1.2亿".parseCompactCount())
        assertEquals(1234L, "1 234".parseCompactCount())
        assertEquals(1234L, "1 234".parseCompactCount())
        assertEquals(2500000000L, "2.5B".parseCompactCount())
    }

    @Test
    fun `parseCompactCount returns null on garbage`() {
        assertNull("abc".parseCompactCount())
        assertNull("".parseCompactCount())
        assertNull("K".parseCompactCount())
        assertNull("1.2.3K".parseCompactCount())
        assertNull("99999999999999999999".parseCompactCount())
        assertNull("9999999999999999999亿".parseCompactCount())
    }
}
