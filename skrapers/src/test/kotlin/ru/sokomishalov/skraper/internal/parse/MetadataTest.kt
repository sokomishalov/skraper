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
import org.junit.jupiter.api.Test

class MetadataTest {

    @Test
    fun `openGraph reads og and twitter tags`() {
        val doc = Jsoup.parse(
            """<html><head>
            <meta property="og:title" content="T">
            <meta property="og:image" content="https://x/i.png">
            <meta name="twitter:card" content="summary">
            </head></html>"""
        )
        assertEquals(mapOf("title" to "T", "image" to "https://x/i.png", "card" to "summary"), doc.openGraph())
    }

    @Test
    fun `jsonLd flattens graph`() {
        val doc = Jsoup.parse(
            """<html><head>
            <script type="application/ld+json">{"@graph":[{"@type":"A"},{"@type":"B"}]}</script>
            <script type="application/ld+json">{"@type":"C"}</script>
            <script type="application/ld+json">not json</script>
            </head></html>"""
        )
        assertEquals(listOf("A", "B", "C"), doc.jsonLd().map { it["@type"].asText() })
    }
}
