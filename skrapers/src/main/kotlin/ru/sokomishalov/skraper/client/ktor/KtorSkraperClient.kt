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
package ru.sokomishalov.skraper.client.ktor

import io.ktor.client.*
import io.ktor.client.engine.ProxyBuilder
import io.ktor.client.engine.http
import io.ktor.client.plugins.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpHeaders.UnsafeHeadersList
import io.ktor.http.HttpMethod
import io.ktor.http.content.*
import io.ktor.util.*
import io.ktor.utils.io.*
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.consts.DEFAULT_CONNECTION_TIMEOUT
import ru.sokomishalov.skraper.internal.consts.DEFAULT_READ_TIMEOUT
import ru.sokomishalov.skraper.internal.net.parseSetCookies
import ru.sokomishalov.skraper.internal.nio.aWrite
import java.io.File
import java.nio.ByteBuffer
import io.ktor.client.statement.HttpResponse as KtorHttpResponse

class KtorSkraperClient(
    private val client: HttpClient = DEFAULT_CLIENT
) : SkraperClient {

    constructor(config: SkraperClientConfig) : this(buildClient(config))

    override suspend fun request(request: HttpRequest): HttpResponse {
        return request
            .call()
            .let {
                HttpResponse(
                    status = it.status.value,
                    headers = it.headers.toMap().mapValues { (_, v) -> v.toString() },
                    body = it.bodyAsChannel().toByteArray(),
                    cookies = parseSetCookies(it.headers.getAll(HttpHeaders.SetCookie).orEmpty())
                )
            }
    }

    override suspend fun download(request: HttpRequest, destFile: File) {
        val response = request.call()
        if (response.status.value !in 200..299) throw HttpStatusException(response.status.value, request.url)

        val channel = response.bodyAsChannel()
        try {
            channel.toBuffers().aWrite(destFile)
        } catch (e: java.io.IOException) {
            destFile.delete()
            throw e
        }
    }

    private fun ByteReadChannel.toBuffers() = this.let { channel ->
        flow {
            while (true) {
                val buf = ByteBuffer.allocate(DEFAULT_BUFFER_SIZE)
                if (channel.readAvailable(buf) == -1) break
                buf.flip()
                if (buf.hasRemaining()) emit(buf)
            }
        }
    }

    private suspend fun HttpRequest.call(): KtorHttpResponse {
        return client.request(urlString = url) {
            method = HttpMethod.parse(this@call.method.name)
            this@call.headers.filterKeys { it !in UnsafeHeadersList }.forEach { (k, v) -> header(k, v) }
            this@call.body?.let {
                setBody(ByteArrayContent(
                    bytes = it,
                    contentType = headers[HttpHeaders.ContentType]?.let { t -> ContentType.parse(t) }
                ))
            }
        }
    }


    companion object {
        /**
         * Unauthenticated HTTP proxies only: Ktor engines have no SOCKS support and no safe proxy authentication.
         */
        @JvmStatic
        fun buildClient(config: SkraperClientConfig): HttpClient {
            val proxy = config.proxy
            if (proxy?.type == ProxyType.SOCKS) {
                throw UnsupportedOperationException("SOCKS proxy is not supported by KtorSkraperClient, use OkHttpSkraperClient")
            }

            if (proxy?.username != null) {
                // Ktor CIO has no proxy authentication of its own: the only way is a request header, which for https
                // targets is sent on CONNECT and then on to the origin inside the tunnel, leaking the credentials.
                throw UnsupportedOperationException("Authenticated proxy is not supported by KtorSkraperClient, use OkHttpSkraperClient")
            }

            return HttpClient {
                followRedirects = config.followRedirects
                engine {
                    if (proxy != null) this.proxy = ProxyBuilder.http("http://${proxy.host}:${proxy.port}")
                }
                install(HttpTimeout) {
                    requestTimeoutMillis = config.readTimeout.toMillis()
                    connectTimeoutMillis = config.connectTimeout.toMillis()
                }
            }
        }

        @JvmStatic
        val DEFAULT_CLIENT: HttpClient = HttpClient {
            followRedirects = true
            install(HttpTimeout) {
                requestTimeoutMillis = DEFAULT_READ_TIMEOUT.toMillis()
                connectTimeoutMillis = DEFAULT_CONNECTION_TIMEOUT.toMillis()
            }
        }
    }
}