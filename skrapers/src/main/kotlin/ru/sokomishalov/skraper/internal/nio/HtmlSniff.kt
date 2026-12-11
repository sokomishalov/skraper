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

import java.io.File

private const val SNIFF_BYTES = 512

/**
 * Cheap check whether a downloaded "media" file is really an HTML (or HTML-wrapped XML) page:
 * looks at the first 512 bytes, skipping a UTF-8 BOM and whitespace.
 */
internal fun File.looksLikeHtml(): Boolean {
    val head = inputStream().use { input ->
        val buf = ByteArray(SNIFF_BYTES)
        val n = input.read(buf)
        if (n <= 0) return false
        String(buf, 0, n, Charsets.UTF_8)
    }
    var text = head.trimStart('\uFEFF', ' ', '\t', '\r', '\n').lowercase()
    while (text.startsWith("<!--")) {
        val end = text.indexOf("-->")
        if (end < 0) return false
        text = text.substring(end + 3).trimStart()
    }
    return text.startsWith("<!doctype html") ||
            text.startsWith("<html") ||
            text.startsWith("<head>") || text.startsWith("<head ") ||
            (text.startsWith("<?xml") && text.contains("<html"))
}
