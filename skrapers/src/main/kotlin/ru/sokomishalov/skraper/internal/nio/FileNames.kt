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

private val UNSAFE_FILE_NAME_CHARS = Regex("[^\\p{L}\\p{N}._-]")
private val SAFE_EXTENSION = Regex("[a-z0-9]{1,8}")
private const val MAX_FILE_NAME_LENGTH = 200

/**
 * File name safe to put in any directory: every code point that is not a Unicode letter or digit, `.`, `_` or `-`
 * becomes `_` (so no separators or control chars survive, Cyrillic and other scripts do), at most 200 code points;
 * empty and dot-only names (`.`, `..`) become [fallback].
 */
internal fun String.toSafeFileName(fallback: String = "media"): String {
    val replaced = replace(UNSAFE_FILE_NAME_CHARS, "_")
    // cut by code points, never in the middle of a surrogate pair
    val cleaned = if (replaced.codePointCount(0, replaced.length) > MAX_FILE_NAME_LENGTH) {
        replaced.substring(0, replaced.offsetByCodePoints(0, MAX_FILE_NAME_LENGTH))
    } else {
        replaced
    }
    return if (cleaned.all { it == '.' }) fallback else cleaned
}

/**
 * Lowercased extension when it is 1-8 ASCII letters/digits, else null.
 */
internal fun String.toSafeExtension(): String? = lowercase().takeIf { SAFE_EXTENSION.matches(it) }
