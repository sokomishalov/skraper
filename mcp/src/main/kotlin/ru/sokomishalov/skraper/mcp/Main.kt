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
@file:JvmName("Main")

package ru.sokomishalov.skraper.mcp

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.Sink
import kotlinx.io.Source
import kotlinx.io.buffered
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.ProxyConfig
import ru.sokomishalov.skraper.client.SkraperClientConfig
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.time.Duration
import kotlin.system.exitProcess

internal const val PROXY_ENV = "SKRAPER_PROXY"
internal const val TIMEOUT_ENV = "SKRAPER_TIMEOUT_SECONDS"

/**
 * MCP server over stdio: JSON-RPC on stdin/stdout, logs on stderr.
 *
 * Config via env: [PROXY_ENV] (`scheme://[user:password@]host:port`: http(s) with or without credentials, socks5 without credentials)
 * and [TIMEOUT_ENV] (connect and read timeout).
 */
fun main() {
    // stdout belongs to the MCP transport; anything else printing to System.out (e.g. the ffmpeg check in skrapers) goes to stderr
    val mcpOut = FileOutputStream(FileDescriptor.out)
    System.setOut(System.err)

    try {
        configureFromEnv(System.getenv())
    } catch (e: IllegalArgumentException) {
        System.err.println("skraper-mcp: ${e.message}")
        exitProcess(2)
    }

    runBlocking {
        serve(buildServer(), System.`in`.asSource().buffered(), mcpOut.asSink().buffered())
    }
    // OkHttp dispatcher threads are non-daemon and idle for up to a minute: exit as soon as the client closes stdin
    exitProcess(0)
}

/**
 * Serves one MCP session over [input]/[output] and returns when the transport closes (EOF on [input]).
 */
internal suspend fun serve(server: Server, input: Source, output: Sink) {
    val transport = StdioServerTransport(input, output)
    val closed = CompletableDeferred<Unit>()
    // registered before createSession starts reading: an immediate EOF would otherwise close the transport before anyone listens
    transport.onClose { closed.complete(Unit) }
    server.createSession(transport)
    closed.await()
}

internal fun buildServer(): Server = Server(
    serverInfo = Implementation(name = "skraper", version = SkraperTools.javaClass.`package`?.implementationVersion ?: "dev"),
    options = ServerOptions(capabilities = ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false))),
    instructions = "Scrapes public posts, page info and media from social networks and sites by URL, without login. " +
            "Call list_providers to see supported sources, get_posts / get_page_info with a page URL, resolve_media / download_media for media URLs from posts.",
).also(SkraperTools::register)

/**
 * Configures [Skrapers] from env; a config the HTTP client can't honour (e.g. an authenticated SOCKS proxy) is an [IllegalArgumentException].
 *
 * The module has okhttp and no ktor client on the classpath, so the auto-detected client is OkHttp:
 * HTTP(S) proxies with or without credentials, SOCKS proxies without credentials.
 */
internal fun configureFromEnv(env: Map<String, String>) {
    val config = clientConfigFromEnv(env)
    try {
        Skrapers.configure(config)
    } catch (e: UnsupportedOperationException) {
        throw IllegalArgumentException("Invalid $PROXY_ENV: ${e.message}")
    } catch (e: IllegalStateException) {
        throw IllegalArgumentException("Invalid $PROXY_ENV: ${e.message}")
    }
}

/**
 * Error messages never contain the proxy value because it may hold a password.
 */
internal fun clientConfigFromEnv(env: Map<String, String>): SkraperClientConfig {
    val defaults = SkraperClientConfig()
    val proxy = env[PROXY_ENV]?.takeIf { it.isNotBlank() }?.let {
        try {
            ProxyConfig.parse(it)
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid $PROXY_ENV: ${e.message}, expected scheme://[user:password@]host:port")
        }
    }
    val timeout = env[TIMEOUT_ENV]?.takeIf { it.isNotBlank() }?.let {
        val seconds = it.trim().toLongOrNull()?.takeIf { s -> s > 0 } ?: throw IllegalArgumentException("Invalid $TIMEOUT_ENV '$it', expected a positive number of seconds")
        Duration.ofSeconds(seconds)
    }
    return defaults.copy(
        proxy = proxy,
        connectTimeout = timeout ?: defaults.connectTimeout,
        readTimeout = timeout ?: defaults.readTimeout,
    )
}
