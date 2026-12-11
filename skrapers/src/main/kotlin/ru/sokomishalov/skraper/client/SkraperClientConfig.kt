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
package ru.sokomishalov.skraper.client

import ru.sokomishalov.skraper.internal.consts.DEFAULT_CONNECTION_TIMEOUT
import ru.sokomishalov.skraper.internal.consts.DEFAULT_READ_TIMEOUT
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.net.URISyntaxException
import java.net.URLDecoder
import java.time.Duration

enum class ProxyType { HTTP, SOCKS }

data class ProxyConfig @JvmOverloads constructor(
    val type: ProxyType = ProxyType.HTTP,
    val host: String,
    val port: Int,
    val username: String? = null,
    val password: String? = null,
) {

    fun toJavaProxy(): Proxy = Proxy(
        when (type) {
            ProxyType.HTTP -> Proxy.Type.HTTP
            ProxyType.SOCKS -> Proxy.Type.SOCKS
        },
        InetSocketAddress.createUnresolved(host, port)
    )

    override fun toString(): String = "ProxyConfig(type=$type, host=$host, port=$port, username=$username, password=${if (password != null) "***" else null})"

    companion object {
        /**
         * Parses `scheme://[user[:password]@]host:port`; schemes http/https map to HTTP, socks/socks5 to SOCKS.
         *
         * `https` is only an alias: the proxy is an HTTP CONNECT proxy spoken to in plain text (https targets are still
         * tunnelled end-to-end, but the proxy credentials and plain http traffic are not encrypted on the way to the proxy).
         * User and password must be percent-encoded.
         *
         * @throws IllegalArgumentException for an invalid url; the message and cause never contain [url], which may hold a password
         */
        @JvmStatic
        fun parse(url: String): ProxyConfig {
            val uri = try {
                URI(url.trim())
            } catch (e: URISyntaxException) {
                // e.message and e.input contain the url: keep only the reason, and no cause
                throw IllegalArgumentException("Invalid proxy url: ${e.reason}")
            }
            val type = when (uri.scheme?.lowercase()) {
                "http", "https" -> ProxyType.HTTP
                "socks", "socks5" -> ProxyType.SOCKS
                else -> throw IllegalArgumentException("Unsupported proxy scheme: ${uri.scheme}")
            }
            val host = uri.host?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("Proxy url has no host")
            require(uri.port in 1..65535) { "Proxy url must contain a valid port" }
            val userInfo = uri.rawUserInfo?.split(":", limit = 2)
            return ProxyConfig(
                type = type,
                host = host,
                port = uri.port,
                username = userInfo?.getOrNull(0)?.decode(),
                password = userInfo?.getOrNull(1)?.decode(),
            )
        }

        private fun String.decode(): String = try {
            URLDecoder.decode(replace("+", "%2B"), "UTF-8")
        } catch (e: IllegalArgumentException) {
            // URLDecoder's message quotes the input
            throw IllegalArgumentException("Invalid proxy url: user and password must be percent-encoded")
        }
    }
}

data class SkraperClientConfig @JvmOverloads constructor(
    val proxy: ProxyConfig? = null,
    val connectTimeout: Duration = DEFAULT_CONNECTION_TIMEOUT,
    val readTimeout: Duration = DEFAULT_READ_TIMEOUT,
    val followRedirects: Boolean = true,
)
