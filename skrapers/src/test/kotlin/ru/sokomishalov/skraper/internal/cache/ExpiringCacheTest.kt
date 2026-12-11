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

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class ExpiringCacheTest {

    private class FakeClock(var now: Instant = Instant.EPOCH) : () -> Instant {
        override fun invoke(): Instant = now
    }

    @Test
    fun `loads once within ttl`() = runBlocking {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val count = AtomicInteger()
        val a = cache.getOrPut("k") { count.incrementAndGet() }
        val b = cache.getOrPut("k") { count.incrementAndGet() }
        assertEquals(1, count.get())
        assertEquals(a, b)
    }

    @Test
    fun `reloads after ttl`() = runBlocking {
        val clock = FakeClock()
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1), clock)
        val count = AtomicInteger()
        cache.getOrPut("k") { count.incrementAndGet() }
        clock.now = clock.now.plusSeconds(59)
        cache.getOrPut("k") { count.incrementAndGet() }
        assertEquals(1, count.get())
        clock.now = clock.now.plusSeconds(2)
        assertEquals(2, cache.getOrPut("k") { count.incrementAndGet() })
        assertEquals(2, count.get())
    }

    @Test
    fun `concurrent getOrPut loads once`() = runBlocking {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val count = AtomicInteger()
        val results = (1..10).map {
            async(Dispatchers.Default) {
                cache.getOrPut("k") {
                    delay(100)
                    count.incrementAndGet()
                }
            }
        }.awaitAll()
        assertEquals(1, count.get())
        assertEquals(List(10) { 1 }, results)
    }

    @Test
    fun `different keys do not block each other`() = runBlocking {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val slow = async(Dispatchers.Default) { cache.getOrPut("slow") { delay(2000); 1 } }
        delay(50)
        val start = System.nanoTime()
        assertEquals(2, cache.getOrPut("fast") { 2 })
        assert(Duration.ofNanos(System.nanoTime() - start) < Duration.ofMillis(1000))
        slow.cancel()
    }

    @Test
    fun `invalidate forces reload`() = runBlocking {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val count = AtomicInteger()
        cache.getOrPut("k") { count.incrementAndGet() }
        cache.invalidate("k")
        assertEquals(2, cache.getOrPut("k") { count.incrementAndGet() })
    }

    @Test
    fun `withRetryOnStale retries exactly once`() = runBlocking {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val loads = AtomicInteger()
        val blocks = AtomicInteger()
        val result = cache.withRetryOnStale("k", { loads.incrementAndGet() }) { v ->
            if (blocks.incrementAndGet() == 1) error("stale") else "ok-$v"
        }
        assertEquals("ok-2", result)
        assertEquals(2, loads.get())
        assertEquals(2, blocks.get())
    }

    @Test
    fun `withRetryOnStale propagates second failure`() {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val loads = AtomicInteger()
        val blocks = AtomicInteger()
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                cache.withRetryOnStale("k", { loads.incrementAndGet() }) { _ ->
                    blocks.incrementAndGet()
                    error("always")
                }
            }
        }
        assertEquals(2, loads.get())
        assertEquals(2, blocks.get())
    }

    @Test
    fun `withRetryOnStale does not retry on cancellation`() {
        val cache = ExpiringCache<String, Int>(Duration.ofMinutes(1))
        val loads = AtomicInteger()
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            runBlocking {
                cache.withRetryOnStale("k", { loads.incrementAndGet() }) { _ ->
                    throw kotlinx.coroutines.CancellationException("cancelled")
                }
            }
        }
        assertEquals(1, loads.get())
        // still cached (not invalidated)
        assertEquals(1, runBlocking { cache.getOrPut("k") { loads.incrementAndGet() } })
        assertEquals(1, loads.get())
    }
}
