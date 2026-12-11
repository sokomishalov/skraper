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
package ru.sokomishalov.skraper.client.spring

import kotlinx.coroutines.reactive.awaitFirst
import io.netty.channel.ChannelOption
import org.springframework.http.HttpMethod
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.reactive.function.client.*
import ru.sokomishalov.skraper.client.HttpRequest
import reactor.netty.http.client.HttpClient
import reactor.netty.transport.ProxyProvider
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.HttpStatusException
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.net.parseSetCookies
import ru.sokomishalov.skraper.internal.nio.aWrite
import java.io.File
import java.net.URI
import java.nio.ByteBuffer


/**
 * @author sokomishalov
 */
class SpringReactiveSkraperClient(
    private val webClient: WebClient = DEFAULT_CLIENT
) : SkraperClient {

    constructor(config: SkraperClientConfig) : this(buildWebClient(config))

    override suspend fun request(request: HttpRequest): HttpResponse {
        return request.exchange { response ->
            response.toEntity<ByteArray>().awaitFirst().let {
                HttpResponse(
                    status = it.statusCode.value(),
                    headers = it.headers.toSingleValueMap(),
                    body = it.body,
                    cookies = parseSetCookies(it.headers.getOrEmpty("Set-Cookie"))
                )
            }
        }
    }

    override suspend fun download(request: HttpRequest, destFile: File) {
        request.exchange {
            val status = it.statusCode().value()
            if (status !in 200..299) {
                it.awaitBodilessEntity()
                throw HttpStatusException(status, request.url)
            }
            try {
                it.bodyToFlow<ByteBuffer>().aWrite(destFile)
            } catch (e: java.io.IOException) {
                destFile.delete()
                throw e
            }
        }
    }

    private suspend fun <T : Any> HttpRequest.exchange(responseHandler: suspend (ClientResponse) -> T): T {
        return webClient
            .method(HttpMethod.valueOf(method.name))
            .uri(URI(url))
            .headers { headers.forEach { (k, v) -> it[k] = v } }
            .apply { body?.let { bodyValue(it) } }
            .awaitExchange(responseHandler)
    }

    companion object {
        /**
         * Built on first access only: the default reactor-netty connector needs spring-context
         * (SmartLifecycle) since Spring 6.1, so a client built from a custom [WebClient] must not trigger it.
         */
        @JvmStatic
        val DEFAULT_CLIENT: WebClient by lazy { defaultBuilder().build() }

        /**
         * HTTP proxies only: SOCKS is not supported by this client.
         */
        @JvmStatic
        fun buildWebClient(config: SkraperClientConfig): WebClient {
            val proxy = config.proxy
            if (proxy?.type == ProxyType.SOCKS) {
                throw UnsupportedOperationException("SOCKS proxy is not supported by SpringReactiveSkraperClient, use OkHttpSkraperClient")
            }

            val httpClient = HttpClient
                .create()
                .followRedirect(config.followRedirects)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, config.connectTimeout.toMillis().toInt())
                .responseTimeout(config.readTimeout)
                .let { client ->
                    if (proxy == null) client else client.proxy { spec ->
                        val builder = spec.type(ProxyProvider.Proxy.HTTP).host(proxy.host).port(proxy.port)
                        proxy.username?.let { user -> builder.username(user).password { proxy.password.orEmpty() } }
                    }
                }

            return defaultBuilder().clientConnector(ReactorClientHttpConnector(httpClient)).build()
        }

        private fun defaultBuilder(): WebClient.Builder = WebClient
            .builder()
            .exchangeStrategies(ExchangeStrategies
                .builder()
                .codecs { cc ->
                    cc.defaultCodecs().apply {
                        maxInMemorySize(-1)
                    }
                }
                .build()
            )
    }
}