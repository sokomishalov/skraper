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

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * Minimal local HTTP proxy that records what it receives. Plain requests get `200 ok` (or a 407 Basic challenge when [requireAuth] and no credentials came); CONNECT always gets a 407 Basic challenge.
 */
class FakeProxy(private val requireAuth: Boolean = false) : Closeable {

    class Received(val requestLine: String, val headers: Map<String, String>)

    private val server = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = server.localPort
    val requests = CopyOnWriteArrayList<Received>()

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { runCatching { handle(socket) } }
            }
        }
    }

    private fun handle(socket: Socket) = socket.use {
        val reader = it.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val line = reader.readLine() ?: return
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val h = reader.readLine() ?: break
            if (h.isEmpty()) break
            headers[h.substringBefore(':').trim().lowercase()] = h.substringAfter(':').trim()
        }
        requests += Received(line, headers)
        val out = it.getOutputStream()
        val response = if (line.startsWith("CONNECT") || (requireAuth && "proxy-authorization" !in headers)) {
            "HTTP/1.1 407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"fake\"\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        } else {
            "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok"
        }
        out.write(response.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    override fun close() = server.close()
}
