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
package ru.sokomishalov.skraper.internal.ffmpeg

import ru.sokomishalov.skraper.client.ProxyConfig
import ru.sokomishalov.skraper.client.ProxyType
import java.net.URLEncoder

/**
 * Builds the argument string for [FfmpegRunner.run]: `[-http_proxy url] [-headers "K: V\r\n…"] -i <input> <extra…> <output>`.
 *
 * Only HTTP proxies are passed (ffmpeg has no SOCKS option for HLS); proxy credentials are percent-encoded.
 * Arguments containing whitespace or quotes are double-quoted (`\"` and `\\` escaped), the form [splitFfmpegArgs] reads back.
 */
internal fun buildFfmpegCommand(
    input: String,
    output: String,
    extra: List<String>,
    proxy: ProxyConfig?,
    headers: Map<String, String>
): String {
    val args = buildList {
        if (proxy != null && proxy.type == ProxyType.HTTP) {
            add("-http_proxy")
            add(proxy.toFfmpegProxyUrl())
        }
        if (headers.isNotEmpty()) {
            add("-headers")
            add(headers.toFfmpegHeaders())
        }
        add("-i")
        add(input)
        addAll(extra)
        add(output)
    }
    return args.joinToString(" ") { it.quoteFfmpegArg() }
}

/**
 * Splits an ffmpeg argument string on whitespace, keeping double-quoted parts together.
 * Inside quotes `\"` and `\\` are unescaped; any other backslash is kept as is.
 */
internal fun splitFfmpegArgs(cmd: String): List<String> {
    val args = mutableListOf<String>()
    val current = StringBuilder()
    var inQuotes = false
    var hasToken = false
    var i = 0
    while (i < cmd.length) {
        val c = cmd[i]
        when {
            inQuotes && c == '\\' && i + 1 < cmd.length && (cmd[i + 1] == '"' || cmd[i + 1] == '\\') -> {
                current.append(cmd[i + 1])
                i++
            }

            c == '"' -> {
                inQuotes = !inQuotes
                hasToken = true
            }

            !inQuotes && c.isWhitespace() -> if (hasToken) {
                args += current.toString()
                current.setLength(0)
                hasToken = false
            }

            else -> {
                current.append(c)
                hasToken = true
            }
        }
        i++
    }
    require(!inQuotes) { "Unterminated quote in ffmpeg command" }
    if (hasToken) args += current.toString()
    return args
}

private fun String.quoteFfmpegArg(): String = when {
    isNotEmpty() && none { it.isWhitespace() || it == '"' } -> this
    else -> buildString {
        append('"')
        this@quoteFfmpegArg.forEach {
            if (it == '"' || it == '\\') append('\\')
            append(it)
        }
        append('"')
    }
}

private fun ProxyConfig.toFfmpegProxyUrl(): String {
    val userInfo = username?.let { user -> user.encode() + password?.let { ":" + it.encode() }.orEmpty() + "@" }.orEmpty()
    return "http://$userInfo$host:$port"
}

private fun Map<String, String>.toFfmpegHeaders(): String = entries.joinToString(separator = "") { (name, value) ->
    require(name.none { it == '\r' || it == '\n' || it == ':' } && value.none { it == '\r' || it == '\n' }) {
        "Header name/value must not contain CR/LF (name: $name)"
    }
    "$name: $value\r\n"
}

private fun String.encode(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")
