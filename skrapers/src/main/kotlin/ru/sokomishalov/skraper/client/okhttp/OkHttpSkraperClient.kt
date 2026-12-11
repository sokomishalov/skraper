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
    "EXPERIMENTAL_API_USAGE",
    "BlockingMethodInNonBlockingContext"
)

package ru.sokomishalov.skraper.client.okhttp

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okio.Buffer
import okio.BufferedSink
import okio.buffer
import okio.sink
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.consts.DEFAULT_CONNECTION_TIMEOUT
import ru.sokomishalov.skraper.internal.consts.DEFAULT_READ_TIMEOUT
import ru.sokomishalov.skraper.internal.net.parseSetCookies
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException


/**
 * Huge appreciation to my russian colleague
 * @see <a href="https://github.com/gildor/kotlin-coroutines-okhttp/blob/master/src/main/kotlin/ru/gildor/coroutines/okhttp/CallAwait.kt">CallAwait.kt</a>
 *
 * Proxies: HTTP(S) with or without credentials, SOCKS without credentials (an authenticated SOCKS proxy throws [UnsupportedOperationException]).
 *
 * @author sokomishalov
 */
class OkHttpSkraperClient(
    private val client: OkHttpClient = DEFAULT_CLIENT
) : SkraperClient {

    constructor(config: SkraperClientConfig) : this(buildClient(config))

    override suspend fun request(request: HttpRequest): HttpResponse {
        return client
            .newCall(request.prepareCall())
            .await()
            .let {
                HttpResponse(
                    status = it.code,
                    headers = it.headers.toMap(),
                    body = withContext(IO) { it.body?.bytes() },
                    cookies = parseSetCookies(it.headers.values("Set-Cookie"))
                )
            }
    }

    override suspend fun download(request: HttpRequest, destFile: File) {
        val response = client
            .newCall(request.prepareCall())
            .await()

        response.use {
            if (!it.isSuccessful) throw HttpStatusException(it.code, request.url)

            withContext(IO) {
                try {
                    destFile.sink().buffer().use { sink ->
                        it.body?.source()?.use { source ->
                            val sinkBuffer: Buffer = sink.buffer
                            val bufferSize = 8 * 1024

                            while (source.read(sinkBuffer, bufferSize.toLong()) != -1L) sink.emit()

                            sink.flush()
                        }
                    }
                } catch (e: IOException) {
                    destFile.delete()
                    throw e
                }
            }
        }
    }

    private fun HttpRequest.prepareCall(): Request {
        return Request
            .Builder()
            .url(url)
            .headers(Headers.headersOf(*(headers.flatMap { (k, v) -> listOf(k, v) }.toTypedArray())))
            .method(
                method = method.name,
                body = body?.createRequest(contentType = headers["Content-Type"])
            )
            .build()
    }

    private suspend fun Call.await(): Response {
        return suspendCancellableCoroutine { continuation ->
            enqueue(object : Callback {
                override fun onResponse(call: Call, response: Response) = continuation.resume(response)
                override fun onFailure(call: Call, e: IOException) = if (continuation.isCancelled.not()) continuation.resumeWithException(e) else Unit
            })

            continuation.invokeOnCancellation {
                runCatching { cancel() }
            }
        }
    }

    private fun ByteArray.createRequest(contentType: String?): RequestBody {
        return object : RequestBody() {
            override fun contentType(): MediaType? = contentType?.toMediaType()
            override fun contentLength(): Long = this@createRequest.size.toLong()
            override fun writeTo(sink: BufferedSink) = sink.write(this@createRequest).run { }
        }
    }

    companion object {
        @JvmStatic
        fun buildClient(config: SkraperClientConfig): OkHttpClient {
            val builder = OkHttpClient
                .Builder()
                .followRedirects(config.followRedirects)
                .followSslRedirects(config.followRedirects)
                .connectTimeout(config.connectTimeout)
                .readTimeout(config.readTimeout)

            config.proxy?.let { proxy ->
                // OkHttp has no SOCKS authentication: credentials would be silently dropped
                if (proxy.type == ProxyType.SOCKS && proxy.username != null) {
                    throw UnsupportedOperationException("SOCKS proxy authentication is not supported by OkHttpSkraperClient")
                }
                builder.proxy(proxy.toJavaProxy())
                if (proxy.type == ProxyType.HTTP && proxy.username != null) {
                    val credentials = Credentials.basic(proxy.username, proxy.password.orEmpty())
                    builder.proxyAuthenticator { _, response ->
                        // already tried these credentials: give up instead of looping
                        if (response.request.header("Proxy-Authorization") != null) return@proxyAuthenticator null
                        response.request.newBuilder().header("Proxy-Authorization", credentials).build()
                    }
                }
            }

            return builder.build()
        }

        @JvmStatic
        val DEFAULT_CLIENT: OkHttpClient = OkHttpClient
            .Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(DEFAULT_CONNECTION_TIMEOUT)
            .readTimeout(DEFAULT_READ_TIMEOUT)
            .build()
    }
}