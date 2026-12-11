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
package ru.sokomishalov.skraper.cli

import com.xenomachina.argparser.ArgParser
import com.xenomachina.argparser.default
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.takeWhile
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.cli.Serialization.LOG
import ru.sokomishalov.skraper.client.ProxyConfig
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.model.Post
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

class Args(parser: ArgParser) {

    val targets by parser.positionalList(
        name = "TARGET",
        help = "TARGET is either a full URL (https://...) or a provider name followed by a second positional PATH to user/community/channel/topic/trend; providers: ${Skrapers.available().joinToString { it.provider }}",
        sizeRange = 1..2
    )

    val limit by parser.storing(
        "-n", "-l", "--limit",
        help = "posts limit (50 by default)"
    ) { toInt() }.default { 50 }

    val outputType by parser.storing(
        "-t", "--type",
        help = "output type, options: ${Serialization.values().joinToString().lowercase()}"
    ) { Serialization.valueOf(uppercase()) }.default { LOG }

    val output by parser.storing(
        "-o", "--output",
        help = "output path, '-' writes to stdout (only the data goes to stdout, logs and progress go to stderr)"
    ) { File(this) }.default { File("") }

    val stdout by parser.flagging(
        "--stdout",
        help = "same as '-o -'"
    )

    val onlyMedia by parser.flagging(
        "-m", "--media-only",
        help = "scrape media only"
    )

    val info by parser.flagging(
        "--info",
        help = "print page info instead of posts"
    )

    val since by parser.storing(
        "--since",
        help = "stop at the first post older than this ISO-8601 date or instant, e.g. 2026-12-01 or 2026-12-01T10:00:00Z"
    ).default { null }

    val proxy by parser.storing(
        "--proxy",
        help = "proxy url: scheme://[user:password@]host:port, schemes: http, https (both a plain-text HTTP CONNECT proxy), socks, socks5 (without credentials)"
    ).default { null }

    val timeout by parser.storing(
        "--timeout",
        help = "connect and read timeout in seconds"
    ).default { null }

    val threads by parser.storing(
        "--parallel-downloads",
        help = "amount of parallel downloads for media items if enabled flag --media-only (4 by default)"
    ) { toInt() }.default { 4 }

    val toStdout: Boolean get() = stdout || output.path == STDOUT
}

internal const val STDOUT = "-"

sealed class Target {
    data class ByUrl(val url: String) : Target()
    data class ByProvider(val skraper: Skraper, val path: String) : Target()
}

/**
 * @param target full URL or provider name
 * @param path required for provider name, forbidden for URL
 * @throws IllegalArgumentException on unknown provider, missing path or extra path for URL
 */
internal fun resolveTarget(target: String, path: String? = null, providers: List<Skraper> = Skrapers.available()): Target {
    if (target.startsWith("http://", ignoreCase = true) || target.startsWith("https://", ignoreCase = true)) {
        require(path == null) { "PATH is only used together with a provider name, not with a URL" }
        return Target.ByUrl(target)
    }
    val skraper = requireNotNull(providers.find { it.provider.equals(target, ignoreCase = true) }) {
        "Unknown provider '$target', pass a full URL or one of: ${providers.joinToString { it.provider }}"
    }
    requireNotNull(path) { "PATH is required after provider name '$target'" }
    return Target.ByProvider(skraper, path)
}

/**
 * Parses ISO-8601 instant, offset date-time, local date-time (UTC) or date (UTC start of day).
 */
internal fun parseSince(value: String): Instant {
    val v = value.trim()
    return runCatching { Instant.parse(v) }
        .recoverCatching { OffsetDateTime.parse(v).toInstant() }
        .recoverCatching { LocalDateTime.parse(v).toInstant(ZoneOffset.UTC) }
        .recoverCatching { LocalDate.parse(v).atStartOfDay().toInstant(ZoneOffset.UTC) }
        .getOrElse { throw IllegalArgumentException("Invalid --since value '$value', expected ISO-8601 date or instant, e.g. 2026-12-01") }
}

/**
 * Stops at the first post older than [since]; posts without date pass.
 */
internal fun Flow<Post>.takeSince(since: Instant?): Flow<Post> {
    if (since == null) return this
    return takeWhile { post -> post.publishedAt?.isBefore(since) != true }
}

/**
 * The error message never contains the original value because it may hold a password.
 */
internal fun parseProxyOption(value: String?): ProxyConfig? {
    if (value == null) return null
    return try {
        ProxyConfig.parse(value)
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("Invalid --proxy value: ${e.message}, expected scheme://[user:password@]host:port")
    }
}

internal fun parseTimeout(value: String?): Duration? {
    if (value == null) return null
    val seconds = value.trim().toLongOrNull()
    require(seconds != null && seconds > 0) { "Invalid --timeout value '$value', expected positive amount of seconds" }
    return Duration.ofSeconds(seconds)
}

internal fun buildClientConfig(proxy: String?, timeout: String?): SkraperClientConfig {
    val base = SkraperClientConfig(proxy = parseProxyOption(proxy))
    return parseTimeout(timeout)?.let { base.copy(connectTimeout = it, readTimeout = it) } ?: base
}

internal val Target.ByProvider.requestPath: String get() = "/${path.removePrefix("/")}"
