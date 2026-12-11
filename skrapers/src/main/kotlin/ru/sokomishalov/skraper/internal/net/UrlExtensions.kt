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

package ru.sokomishalov.skraper.internal.net

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import ru.sokomishalov.skraper.client.HttpMethodType
import ru.sokomishalov.skraper.client.HttpMethodType.GET
import ru.sokomishalov.skraper.client.HttpMethodType.HEAD
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.SkraperClientConfig
import java.io.DataOutputStream
import java.net.Authenticator
import java.net.HttpURLConnection
import java.net.PasswordAuthentication
import java.net.HttpURLConnection.*
import java.net.URL
import java.util.*

private const val MAX_REDIRECTS = 10
private val REDIRECT_STATUSES = setOf(HTTP_MOVED_TEMP, HTTP_MOVED_PERM, HTTP_SEE_OTHER, 307, 308)

@PublishedApi
internal suspend fun URL.openRedirectableConnection(
    method: HttpMethodType = GET,
    headers: Map<String, String> = emptyMap(),
    body: ByteArray? = null,
    config: SkraperClientConfig = SkraperClientConfig()
): HttpURLConnection = withContext(IO) {
    var url = this@openRedirectableConnection
    var currentMethod = method
    var currentHeaders = headers
    var currentBody = body
    var conn = url.open(config).apply { applyData(currentMethod, currentHeaders, currentBody, config) }
    var hops = 0

    while (config.followRedirects && hops++ < MAX_REDIRECTS && conn.responseCode in REDIRECT_STATUSES) {
        val status = conn.responseCode
        val location = conn.getHeaderField("Location") ?: break
        val setCookie = conn.headerFields.entries
            .filter { (k, _) -> k.equals("Set-Cookie", ignoreCase = true) }
            .flatMap { (_, v) -> v }
            .joinToString("; ") { it.substringBefore(';') }

        url = URL(url, location)

        // 301/302/303 turn a body-carrying request into a plain GET, 307/308 repeat it as is
        if (status in listOf(HTTP_MOVED_TEMP, HTTP_MOVED_PERM, HTTP_SEE_OTHER) && currentMethod != GET && currentMethod != HEAD) {
            currentMethod = GET
            currentBody = null
            currentHeaders = currentHeaders.filterKeys { !it.equals("Content-Type", true) && !it.equals("Content-Length", true) }
        }
        if (setCookie.isNotEmpty()) {
            val userCookie = currentHeaders.entries.firstOrNull { it.key.equals("Cookie", ignoreCase = true) }?.value
            currentHeaders = currentHeaders.filterKeys { !it.equals("Cookie", ignoreCase = true) } +
                    ("Cookie" to listOfNotNull(userCookie, setCookie).joinToString("; "))
        }

        conn = url.open(config).apply { applyData(currentMethod, currentHeaders, currentBody, config) }
    }

    conn
}

val String.path: String
    get() = URL(this).path

val String.host: String
    get() = URL(this).host

private fun URL.open(config: SkraperClientConfig): HttpURLConnection {
    val proxy = config.proxy
    val conn = (if (proxy != null) openConnection(proxy.toJavaProxy()) else openConnection()) as HttpURLConnection
    if (proxy?.username != null) {
        val credentials = PasswordAuthentication(proxy.username, proxy.password.orEmpty().toCharArray())
        conn.setAuthenticator(object : Authenticator() {
            override fun getPasswordAuthentication(): PasswordAuthentication? =
                if (requestorType == RequestorType.PROXY && requestingPort == proxy.port) credentials else null
        })
        // preemptive header is only safe for plain http targets over an http proxy: for https it would travel to the origin
        if (proxy.type == ProxyType.HTTP && protocol.equals("http", ignoreCase = true)) {
            val token = Base64.getEncoder().encodeToString("${proxy.username}:${proxy.password.orEmpty()}".toByteArray(Charsets.UTF_8))
            conn.setRequestProperty("Proxy-Authorization", "Basic $token")
        }
    }
    // redirects are followed manually above (http -> https included)
    conn.instanceFollowRedirects = false
    return conn
}

private fun HttpURLConnection.applyData(
    method: HttpMethodType,
    headers: Map<String, String>,
    body: ByteArray?,
    config: SkraperClientConfig
) {
    requestMethod = method.name
    headers.forEach { (k, v) -> addRequestProperty(k, v) }
    connectTimeout = config.connectTimeout.toMillis().toInt()
    readTimeout = config.readTimeout.toMillis().toInt()
    body?.let {
        doOutput = true
        DataOutputStream(outputStream).use { wr -> wr.write(it) }
    }
}
