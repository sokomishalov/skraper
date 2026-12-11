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

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class SetCookieTest {

    @Test
    fun `Attributes are dropped`() {
        val cookies = parseSetCookies(listOf("a=1; Path=/; HttpOnly", "b=2; Max-Age=10; Secure"))

        assertEquals(mapOf("a" to "1", "b" to "2"), cookies)
    }

    @Test
    fun `Value may contain equals sign and be empty`() {
        assertEquals(mapOf("t" to "x=y==", "e" to ""), parseSetCookies(listOf("t=x=y==; Path=/", "e=; Path=/")))
    }

    @Test
    fun `Malformed and null values are skipped, later cookie wins`() {
        assertEquals(mapOf("a" to "2"), parseSetCookies(listOf("garbage", null, "=nameless", "a=1", "a=2")))
    }
}
