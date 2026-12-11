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

import java.math.BigDecimal

private val SPACE_GROUPED = Regex("""^\d{1,3}(?: \d{3})+$""")
private val COMMA_GROUPED = Regex("""^\d{1,3}(?:,\d{3})+$""")
private val COUNT_REGEX = Regex("""^(\d+(?:[.,]\d+)?)\s*([kKmMbB万亿])?$""")

/**
 * Parses social-media style counts: `345`, `29,703,597`, `1.2K`, `28M`, `8259.2万`, `1.2亿`, `1 234`.
 * Returns null on garbage.
 */
internal fun String.parseCompactCount(): Long? {
    val s = trim().replace(' ', ' ').replace(' ', ' ')
    if (s.isEmpty()) return null

    // Thousands separators: "1 234", "1 234 567", "29,703,597"
    val plain = when {
        SPACE_GROUPED.matches(s) -> s.replace(" ", "")
        COMMA_GROUPED.matches(s) -> s.replace(",", "")
        else -> s.replace(" ", "")
    }

    val match = COUNT_REGEX.matchEntire(plain) ?: return null
    val (numberPart, suffix) = match.destructured
    val multiplier = when (suffix) {
        "" -> 1L
        "k", "K" -> 1_000L
        "m", "M" -> 1_000_000L
        "b", "B" -> 1_000_000_000L
        "万" -> 10_000L
        "亿" -> 100_000_000L
        else -> return null
    }
    // A comma is a decimal separator only when a suffix follows ("1,2K"); bare "1,5" is ambiguous.
    val normalized = when {
        numberPart.contains(',') && suffix.isNotEmpty() -> numberPart.replace(',', '.')
        numberPart.contains(',') -> return null
        else -> numberPart
    }
    return runCatching { BigDecimal(normalized).multiply(BigDecimal.valueOf(multiplier)).longValueExact() }.getOrNull()
}
