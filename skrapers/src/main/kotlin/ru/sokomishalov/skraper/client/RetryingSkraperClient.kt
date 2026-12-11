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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File
import java.io.IOException
import java.time.Duration

/**
 * Decorator that retries transient failures of [delegate]: [retryStatuses] responses and [IOException]s.
 *
 * Backoff doubles after every attempt starting from [initialBackoff], capped at 30 s; a numeric `Retry-After` header (seconds, also capped at 30 s) wins over it.
 * After [maxAttempts] a retryable response is returned as is, and an exception is rethrown.
 * Coroutine cancellation is never retried.
 */
class RetryingSkraperClient @JvmOverloads constructor(
    private val delegate: SkraperClient,
    private val maxAttempts: Int = 3,
    private val initialBackoff: Duration = Duration.ofMillis(500),
    private val retryStatuses: Set<Int> = setOf(429, 500, 502, 503, 504)
) : SkraperClient {

    override suspend fun request(request: HttpRequest): HttpResponse {
        var attempt = 1
        while (true) {
            val response = try {
                delegate.request(request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= maxAttempts) throw e
                delay(backoff(attempt, null))
                attempt++
                continue
            }
            if (response.status !in retryStatuses || attempt >= maxAttempts) return response
            delay(backoff(attempt, response.headers))
            attempt++
        }
    }

    override suspend fun download(request: HttpRequest, destFile: File) {
        var attempt = 1
        while (true) {
            try {
                return delegate.download(request, destFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                val retryable = e !is HttpStatusException || e.status in retryStatuses
                if (!retryable || attempt >= maxAttempts) throw e
                delay(backoff(attempt, null))
                attempt++
            }
        }
    }

    internal fun backoff(attempt: Int, headers: Map<String, String>?): Long {
        val retryAfter = headers
            ?.entries
            ?.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }
            ?.value
            ?.trim()
            ?.toLongOrNull()
            ?.takeIf { it >= 0 }
        if (retryAfter != null) return minOf(retryAfter, MAX_BACKOFF_MILLIS / 1000) * 1000
        return minOf(initialBackoff.toMillis() shl (attempt - 1).coerceIn(0, 20), MAX_BACKOFF_MILLIS)
    }

    private companion object {
        const val MAX_BACKOFF_MILLIS = 30_000L
    }

}
