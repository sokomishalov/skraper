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
package ru.sokomishalov.skraper.internal.serialization

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class JacksonExtensionsTest {

    private val json = """{"s":null,"n":null,"o":{"x":null,"y":"v","z":7},"a":[null,{"k":1}]}""".readJsonNodes()!!

    @Test
    fun `explicit JSON null is absent for every helper`() {
        assertNull(json.getByPath("s"))
        assertNull(json.getString("s"))
        assertNull(json.getInt("n"))
        assertNull(json.getLong("n"))
        assertNull(json.getDouble("n"))
        assertNull(json.getString("o.x"))
        assertNull(json.getByPath("a.0"))
    }

    @Test
    fun `missing paths are absent`() {
        assertNull(json.getByPath("nope"))
        assertNull(json.getString("o.nope"))
        assertNull(json.getInt("a.5.k"))
    }

    @Test
    fun `present values are read`() {
        assertEquals("v", json.getString("o.y"))
        assertEquals("v", json.getString("o/y", delimiter = "/"))
        assertEquals(7, json.getInt("o.z"))
        assertEquals(7L, json.getLong("o.z"))
        assertEquals(7.0, json.getDouble("o.z"))
        assertEquals(1, json.getInt("a.1.k"))
    }

    @Test
    fun `first-by-path skips explicit nulls and missing nodes`() {
        assertEquals("v", json.getFirstByPath("o.x", "o.nope", "o.y")?.asText())
        assertNull(json.getFirstByPath("s", "o.x", "nope"))
    }
}
