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
@file:Suppress(
    "BlockingMethodInNonBlockingContext"
)

package ru.sokomishalov.skraper.client.jdk

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.internal.net.openRedirectableConnection
import ru.sokomishalov.skraper.internal.net.parseSetCookies
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Client based on [HttpURLConnection].
 *
 * Proxy credentials are given to the JDK through a per-connection `Authenticator`; plain http targets over an http proxy
 * additionally get a preemptive `Proxy-Authorization: Basic` header. The header is never sent to https origins.
 * The JDK disables Basic authentication for https (CONNECT) tunnels by default
 * (`jdk.http.auth.tunneling.disabledSchemes=Basic`) and this library does not change that global property: to use a
 * Basic-authenticated proxy for https targets either start the JVM with `-Djdk.http.auth.tunneling.disabledSchemes=`
 * or use [ru.sokomishalov.skraper.client.okhttp.OkHttpSkraperClient].
 * SOCKS proxies work without credentials only: an authenticated SOCKS proxy throws [UnsupportedOperationException].
 *
 * [request] returns 4xx/5xx responses with their (error) body, like the other clients; [download] throws for non-2xx.
 */
class JdkSkraperClient @JvmOverloads constructor(
    private val config: SkraperClientConfig = SkraperClientConfig()
) : SkraperClient {

    init {
        val proxy = config.proxy
        // the JDK reads SOCKS credentials only from the global Authenticator, so they would be silently dropped
        if (proxy != null && proxy.type == ProxyType.SOCKS && proxy.username != null) {
            throw UnsupportedOperationException("SOCKS proxy authentication is not supported by JdkSkraperClient")
        }
    }

    override suspend fun request(request: HttpRequest): HttpResponse {
        return withContext(IO) {
            with(request.connection()) {
                val setCookies = headerFields.entries
                    .filter { (k, _) -> k.equals("Set-Cookie", ignoreCase = true) }
                    .flatMap { (_, v) -> v }

                HttpResponse(
                    status = responseCode,
                    headers = headerFields.filterKeys { it != null }.mapValues { (_, v) -> v.toString() },
                    // 4xx/5xx come back as a response like the other clients do; inputStream would throw for them
                    body = (if (responseCode >= 400) errorStream else inputStream)?.use { it.readBytes() },
                    cookies = parseSetCookies(setCookies)
                )
            }
        }
    }

    override suspend fun download(request: HttpRequest, destFile: File) {
        withContext(IO) {
            val conn = request.connection()
            val status = conn.responseCode
            if (status !in 200..299) {
                runCatching { conn.errorStream?.close() }
                throw HttpStatusException(status, request.url)
            }
            try {
                conn.inputStream.use { input -> destFile.outputStream().use { input.copyTo(it) } }
            } catch (e: IOException) {
                destFile.delete()
                throw e
            }
        }
    }

    private suspend fun HttpRequest.connection(): HttpURLConnection {
        return URL(url).openRedirectableConnection(
            method = method,
            headers = headers,
            body = body,
            config = config
        )
    }
}
