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

import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.serialization.JSON_MAPPER

/**
 * Returns the nearest enclosing `{...}` object around the first occurrence of [marker],
 * using string/escape aware brace matching, or null if not found.
 */
internal fun String.extractJsonObjectAround(marker: String): String? {
    val markerIdx = indexOf(marker)
    if (markerIdx < 0) return null
    val markerEnd = markerIdx + marker.length

    // Walk candidate '{' positions backwards from the marker; accept the nearest one whose
    // string-aware matched span contains the whole marker and is valid JSON. This is robust to
    // stray quotes or braces in surrounding HTML/JS text, which a forward pre-scan is not.
    var candidate = lastIndexOf('{', markerIdx)
    while (candidate >= 0) {
        val end = matchingEnd(candidate)
        if (end != null && end >= markerEnd - 1) {
            val span = substring(candidate, end + 1)
            if (runCatching { JSON_MAPPER.readTree(span) }.getOrNull()?.isObject == true) return span
        }
        candidate = if (candidate == 0) -1 else lastIndexOf('{', candidate - 1)
    }
    return null
}

/**
 * Returns the JSON object/array starting right after [prefix] (e.g. `window.__PINIA_STATE__=`), or null.
 */
internal fun String.extractJsonAfter(prefix: String): String? {
    val idx = indexOf(prefix)
    if (idx < 0) return null
    var start = idx + prefix.length
    while (start < length && this[start].isWhitespace()) start++
    if (start >= length || (this[start] != '{' && this[start] != '[')) return null
    val end = matchingEnd(start) ?: return null
    return substring(start, end + 1)
}

/**
 * Body of `<script id="...">`, or null.
 */
internal fun Document.scriptJson(id: String): String? {
    val script = getElementById(id) ?: return null
    return script.data().takeIf { it.isNotBlank() } ?: script.html().takeIf { it.isNotBlank() }
}

/**
 * Decodes JS string escapes: `\"`, `\\`, `\/`, `\n`, `\r`, `\t`, `\uXXXX`.
 */
internal fun String.unescapeJsString(): String {
    if (indexOf('\\') < 0) return this
    val sb = StringBuilder(length)
    var i = 0
    while (i < length) {
        val c = this[i]
        if (c != '\\' || i + 1 >= length) {
            sb.append(c)
            i++
            continue
        }
        val n = this[i + 1]
        when (n) {
            'n' -> sb.append('\n').also { i += 2 }
            'r' -> sb.append('\r').also { i += 2 }
            't' -> sb.append('\t').also { i += 2 }
            'b' -> sb.append('\b').also { i += 2 }
            'f' -> sb.append('\u000C').also { i += 2 }
            'u' -> {
                val hex = if (i + 6 <= length) substring(i + 2, i + 6) else null
                val code = if (hex != null && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) hex.toInt(16) else null
                if (code != null) {
                    sb.append(code.toChar())
                    i += 6
                } else {
                    sb.append(n)
                    i += 2
                }
            }
            else -> sb.append(n).also { i += 2 } // \" \\ \/ and unknown escapes
        }
    }
    return sb.toString()
}

private fun String.matchingEnd(start: Int): Int? {
    val openCh = this[start]
    val closeCh = if (openCh == '{') '}' else ']'
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until length) {
        val c = this[i]
        if (inString) {
            when {
                escaped -> escaped = false
                c == '\\' -> escaped = true
                c == '"' -> inString = false
            }
            continue
        }
        when (c) {
            '"' -> inString = true
            openCh -> depth++
            closeCh -> if (--depth == 0) return i
        }
    }
    return null
}
