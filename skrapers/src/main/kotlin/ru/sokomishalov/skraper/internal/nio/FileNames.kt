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

private val UNSAFE_FILE_NAME_CHARS = Regex("[^\\p{L}\\p{M}\\p{N}._-]")
private val SAFE_EXTENSION = Regex("[a-z0-9]{1,8}")

// file systems limit names in bytes (ext4 NAME_MAX is 255), leaving room for the extension and a counter
private const val MAX_FILE_NAME_BYTES = 200

/**
 * File name safe to put in any directory: every code point that is not a Unicode letter, combining mark or digit,
 * `.`, `_` or `-` becomes `_` (so no separators or control chars survive, Cyrillic, Devanagari and other scripts do),
 * at most 200 UTF-8 bytes, cut at a code point boundary; empty and dot-only names (`.`, `..`) become [fallback].
 */
internal fun String.toSafeFileName(fallback: String = "media"): String {
    val cleaned = replace(UNSAFE_FILE_NAME_CHARS, "_").truncateUtf8(MAX_FILE_NAME_BYTES)
    return if (cleaned.all { it == '.' }) fallback else cleaned
}

/**
 * Longest prefix whose UTF-8 encoding fits [maxBytes], never cutting a surrogate pair in half.
 */
private fun String.truncateUtf8(maxBytes: Int): String {
    var bytes = 0
    var i = 0
    while (i < length) {
        val codePoint = codePointAt(i)
        bytes += when {
            codePoint < 0x80 -> 1
            codePoint < 0x800 -> 2
            codePoint < 0x10000 -> 3
            else -> 4
        }
        if (bytes > maxBytes) return substring(0, i)
        i += Character.charCount(codePoint)
    }
    return this
}

/**
 * Lowercased extension when it is 1-8 ASCII letters/digits, else null.
 */
internal fun String.toSafeExtension(): String? = lowercase().takeIf { SAFE_EXTENSION.matches(it) }
