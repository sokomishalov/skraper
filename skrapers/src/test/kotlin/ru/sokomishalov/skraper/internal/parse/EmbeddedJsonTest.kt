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

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class EmbeddedJsonTest {

    @Test
    fun `extractJsonObjectAround finds wall_get object`() {
        val input = """xx{"a":{"method":"wall.get","response":{"s":"}{"}}}yy"""
        assertEquals("""{"method":"wall.get","response":{"s":"}{"}}""", input.extractJsonObjectAround(""""method":"wall.get""""))
    }

    @Test
    fun `extractJsonObjectAround returns null without marker`() {
        assertNull("{}".extractJsonObjectAround("nope"))
    }

    @Test
    fun `extractJsonAfter reads pinia state`() {
        assertEquals("""{"a":1}""", """window.__PINIA_STATE__={"a":1};x""".extractJsonAfter("window.__PINIA_STATE__="))
    }

    @Test
    fun `extractJsonAfter reads arrays and ignores braces in strings`() {
        assertEquals("""[1,{"k":"]"}]""", """v=[1,{"k":"]"}]; z""".extractJsonAfter("v="))
        assertNull("v=garbage".extractJsonAfter("v="))
    }

    @Test
    fun `scriptJson reads script body by id`() {
        val doc = Jsoup.parse("""<html><body><script id="state" type="application/json">{"x":1}</script></body></html>""")
        assertEquals("""{"x":1}""", doc.scriptJson("state"))
        assertNull(doc.scriptJson("missing"))
    }

    @Test
    fun unescapeJsString() {
        assertEquals("""a"b\c é""", """a\"b\\c é""".unescapeJsString())
    }
}
