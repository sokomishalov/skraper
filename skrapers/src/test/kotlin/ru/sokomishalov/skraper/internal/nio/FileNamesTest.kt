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
package ru.sokomishalov.skraper.internal.nio

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class FileNamesTest {

    @Test
    fun `file names keep only safe characters`() {
        assertEquals("post-1_a.b", "post-1_a.b".toSafeFileName())
        assertEquals(".._.._x", "../../x".toSafeFileName())
        assertEquals(".._.._x", "..\\..\\x".toSafeFileName())
        assertEquals("https___evil.example_a_b_c", "https://evil.example/a/b?c".toSafeFileName())
        assertEquals("C__x", "C:\\x".toSafeFileName())
        assertEquals("_", "\u0000".toSafeFileName())
    }

    @Test
    fun `unicode letters and digits are kept`() {
        assertEquals("Пост_номер_١٢٣", "Пост номер ١٢٣".toSafeFileName())
        assertEquals("видео-1.часть", "видео-1.часть".toSafeFileName())
        assertEquals("微博_𝟙", "微博 𝟙".toSafeFileName())
    }

    @Test
    fun `separators, dot-dot and control chars are replaced in unicode names too`() {
        assertEquals(".._.._пост", "../../пост".toSafeFileName())
        assertEquals(".._.._пост", "..\\..\\пост".toSafeFileName())
        assertEquals("пост__x", "пост\u0000\nx".toSafeFileName())
        assertEquals("a_b_c", "a\u2215b\uFF0Fc".toSafeFileName())
    }

    @Test
    fun `dot-only and empty names fall back`() {
        assertEquals("media", "".toSafeFileName())
        assertEquals("media", ".".toSafeFileName())
        assertEquals("media", "..".toSafeFileName())
        assertEquals("other", "..".toSafeFileName(fallback = "other"))
    }

    @Test
    fun `long names are truncated`() {
        assertEquals(200, "a".repeat(1000).toSafeFileName().length)
        // never cuts a surrogate pair in half
        assertEquals("𝟙".repeat(200), "𝟙".repeat(300).toSafeFileName())
    }

    @Test
    fun `extensions are short alphanumerics or null`() {
        assertEquals("mp4", "mp4".toSafeExtension())
        assertEquals("jpeg", "JPEG".toSafeExtension())
        assertEquals(null, "desktop/../x".toSafeExtension())
        assertEquals(null, "mp4;evil".toSafeExtension())
        assertEquals(null, "".toSafeExtension())
        assertEquals(null, "verylongext".toSafeExtension())
    }
}
