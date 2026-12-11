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

import com.fasterxml.jackson.databind.JsonNode
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes

/**
 * `og:*` and `twitter:*` meta tags keyed without the prefix (`og:title` -> `title`).
 * `og:` wins over `twitter:` on key collisions.
 */
internal fun Document.openGraph(): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    val twitter = LinkedHashMap<String, String>()
    select("meta[property^=og:], meta[name^=og:], meta[name^=twitter:], meta[property^=twitter:]").forEach { meta ->
        val key = meta.attr("property").ifBlank { meta.attr("name") }
        val value = meta.attr("content")
        if (value.isBlank()) return@forEach
        when {
            key.startsWith("og:") -> result.putIfAbsent(key.removePrefix("og:"), value)
            key.startsWith("twitter:") -> twitter.putIfAbsent(key.removePrefix("twitter:"), value)
        }
    }
    twitter.forEach { (k, v) -> result.putIfAbsent(k, v) }
    return result
}

/**
 * Every `application/ld+json` block, with `@graph` arrays flattened and top-level arrays expanded.
 * Blocks that fail to parse are skipped.
 */
internal fun Document.jsonLd(): List<JsonNode> {
    return select("script[type=application/ld+json]").flatMap { script ->
        val node = runCatching { script.data().ifBlank { script.html() }.readJsonNodes() }.getOrNull()
            ?: return@flatMap emptyList()
        val roots = if (node.isArray) node.toList() else listOf(node)
        roots.flatMap { root ->
            val graph = root["@graph"]
            if (graph != null && graph.isArray) graph.toList() else listOf(root)
        }
    }
}
