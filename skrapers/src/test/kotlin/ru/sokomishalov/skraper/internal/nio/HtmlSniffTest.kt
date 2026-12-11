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

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files

class HtmlSniffTest {

    private fun sniff(content: String): Boolean {
        val f = Files.createTempFile("sniff", ".bin").toFile()
        try {
            f.writeText(content)
            return f.looksLikeHtml()
        } finally {
            f.delete()
        }
    }

    @Test
    fun `svg is not html`() {
        assertFalse(sniff("<?xml version=\"1.0\"?>\n<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"))
        assertFalse(sniff("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>"))
    }

    @Test
    fun `json and plain text are not html`() {
        assertFalse(sniff("""{"a": "<html>"}"""))
        assertFalse(sniff("just some text"))
    }

    @Test
    fun `empty file is not html`() {
        assertFalse(sniff(""))
    }

    @Test
    fun `xml with html element is html`() {
        assertTrue(sniff("<?xml version=\"1.0\"?>\n<html xmlns=\"http://www.w3.org/1999/xhtml\"></html>"))
    }

    @Test
    fun `leading comment is skipped`() {
        assertTrue(sniff("<!-- comment -->\n<html>"))
    }

    @Test
    fun `doctype and head are html`() {
        assertTrue(sniff("﻿  <!DOCTYPE HTML><p>"))
        assertTrue(sniff("<head><title>x</title>"))
    }

    @Test
    fun `header element alone is not html`() {
        assertFalse(sniff("<header>hi</header>"))
    }
}
