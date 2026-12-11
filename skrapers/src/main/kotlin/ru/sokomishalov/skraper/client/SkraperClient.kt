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

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

interface SkraperClient {

    /**
     * execute http request
     */
    suspend fun request(request: HttpRequest): HttpResponse

    /**
     * download files
     *
     * Fails with [HttpStatusException] on a non-2xx status and leaves no file behind.
     * This default implementation buffers the whole body in memory: custom clients should override it with a streaming one.
     */
    suspend fun download(request: HttpRequest, destFile: File) {
        val response = request(request)
        if (response.status !in 200..299) throw HttpStatusException(response.status, request.url)
        response.body?.let { bytes ->
            withContext(IO) {
                try {
                    destFile.outputStream().use { it.write(bytes) }
                } catch (e: IOException) {
                    destFile.delete()
                    throw e
                }
            }
        }
    }

}
