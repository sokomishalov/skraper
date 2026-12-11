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

import java.net.URL

/**
 * Exact host matching for [ru.sokomishalov.skraper.Skraper.supports]: this host equals one of [domains] or is a
 * subdomain of one (`m.vk.com` matches `vk.com`; `ivk.com` and `vk.com.evil.io` do not). Case-insensitive, a trailing dot is ignored.
 */
internal fun String.hostMatches(vararg domains: String): Boolean {
    val host = lowercase().trimEnd('.')
    if (host.isEmpty()) return false
    return domains.any { domain ->
        val d = domain.lowercase()
        host == d || host.endsWith(".$d")
    }
}

/**
 * Lowercased host of this url, null when it is not a parseable url or has no host.
 */
internal fun String.urlHostOrNull(): String? {
    return runCatching { URL(this).host }.getOrNull()?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() }
}

/**
 * [hostMatches] applied to the host of this url; false for a malformed url.
 */
internal fun String.urlHostMatches(vararg domains: String): Boolean {
    return urlHostOrNull()?.hostMatches(*domains) == true
}
