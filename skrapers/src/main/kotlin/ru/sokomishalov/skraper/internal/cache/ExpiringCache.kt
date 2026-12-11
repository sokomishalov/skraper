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
package ru.sokomishalov.skraper.internal.cache

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap

/**
 * Small TTL cache for provider sessions/tokens (client ids, LSD tokens, visitor cookies).
 * Loading is single-flight per key; different keys never wait for each other's loader.
 */
internal class ExpiringCache<K : Any, V : Any>(
    private val ttl: Duration,
    private val clock: () -> Instant = Instant::now,
) {

    private class Entry<V>(val value: V, val expiresAt: Instant)

    private val entries = ConcurrentHashMap<K, Entry<V>>()
    private val locks = ConcurrentHashMap<K, Mutex>()

    suspend fun getOrPut(key: K, loader: suspend () -> V): V {
        fresh(key)?.let { return it }
        return locks.computeIfAbsent(key) { Mutex() }.withLock {
            fresh(key) ?: loader().also { entries[key] = Entry(it, clock().plus(ttl)) }
        }
    }

    fun invalidate(key: K) {
        entries.remove(key)
    }

    private fun fresh(key: K): V? {
        val entry = entries[key] ?: return null
        return if (clock().isBefore(entry.expiresAt)) entry.value else null
    }
}

/**
 * Runs [block] with the cached value; on any failure (except cancellation) drops the cached value,
 * reloads it once and runs [block] again.
 */
internal suspend fun <K : Any, V : Any, R> ExpiringCache<K, V>.withRetryOnStale(
    key: K,
    loader: suspend () -> V,
    block: suspend (V) -> R,
): R {
    return try {
        block(getOrPut(key, loader))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        invalidate(key)
        block(getOrPut(key, loader))
    }
}
