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
package ru.sokomishalov.skraper.internal.ffmpeg

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.OS
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Runs [FfmpegCliRunner] against a fake `ffmpeg` shell script, so it needs no ffmpeg and no network.
 */
@DisabledOnOs(OS.WINDOWS)
class FfmpegCliRunnerTest {

    private val dir: File = Files.createTempDirectory("fake-ffmpeg").toFile()
    private val record = File(dir, "record.txt")
    private val pidFile = File(dir, "pid.txt")

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun fakeFfmpeg(body: String): String {
        val script = File(dir, "ffmpeg")
        script.writeText("#!/bin/sh\ncase \"$*\" in *-version*) exit 0;; esac\necho \$\$ > '${pidFile.path}'\n$body\n")
        script.setExecutable(true)
        return script.path
    }

    private fun runner(script: String, timeout: Duration = Duration.ofMinutes(1)) =
        FfmpegCliRunner(processTimeout = timeout, processLivenessCheckInterval = Duration.ofMillis(10), executable = script)

    @Test
    fun `runs non-interactively and passes the proxy through the environment, not argv`() = runBlocking {
        val script = fakeFfmpeg("echo \"ARGS: $* PROXY: \$http_proxy NO_PROXY: \$no_proxy\" > '${record.path}'")
        val cmd = buildFfmpegCommand("https://cdn/x.m3u8", "/tmp/out.mp4", listOf("-c", "copy"), ru.sokomishalov.skraper.client.ProxyConfig(host = "proxy.local", port = 3128, username = "u", password = "secret"), emptyMap())

        val result = runner(script).execute(cmd)

        assertEquals(0, result.exitCode)
        val line = record.readText().trim()
        assertTrue(line.startsWith("ARGS: -nostdin -y -loglevel error -i https://cdn/x.m3u8 -c copy /tmp/out.mp4 PROXY: http://u:secret@proxy.local:3128 NO_PROXY:"), line)
        assertFalse(line.substringBefore("PROXY:").contains("secret"), line)
    }

    @Test
    fun `chatty output is drained, so the process never blocks, and its tail is kept`() = runBlocking {
        // ~1 MB on stderr: far more than a pipe buffer
        val script = fakeFfmpeg("i=0; while [ \$i -lt 20000 ]; do echo \"line \$i of a very chatty ffmpeg stderr output\" >&2; i=\$((i+1)); done; echo 'Server returned 403 Forbidden' >&2; exit 3")

        val result = runner(script, timeout = Duration.ofSeconds(30)).execute("-i in out")

        assertEquals(3, result.exitCode)
        assertTrue(result.output.trim().endsWith("Server returned 403 Forbidden"), result.output.takeLast(200))
        assertTrue(result.output.length <= 4096, "${result.output.length}")
    }

    @Test
    fun `timeout kills the process`() = runBlocking {
        val script = fakeFfmpeg("exec sleep 30")

        val started = System.nanoTime()
        val result = runner(script, timeout = Duration.ofMillis(300)).execute("-i in out")

        assertEquals(-1, result.exitCode)
        assertTrue(Duration.ofNanos(System.nanoTime() - started) < Duration.ofSeconds(10))
        assertProcessDead()
    }

    @Test
    fun `cancellation kills the process and is rethrown`() = runBlocking {
        val script = fakeFfmpeg("exec sleep 30")
        val r = runner(script)

        val job = async { r.run("-i in out") }
        while (!pidFile.exists() || pidFile.readText().isBlank()) delay(10)
        job.cancel()

        assertFailsWith<CancellationException> { job.await() }
        assertProcessDead()
    }

    @Test
    fun `cancellation right after start still kills the process`() = runBlocking {
        val script = fakeFfmpeg("exec sleep 30")
        var started: Process? = null
        val job = launch {
            val self = coroutineContext.job
            val r = FfmpegCliRunner(
                processTimeout = Duration.ofMinutes(1),
                processLivenessCheckInterval = Duration.ofMillis(10),
                executable = script,
                startProcess = { builder ->
                    builder.start().also {
                        // cancelled while the start is in flight: the coroutine never gets the process back
                        if ("-version" !in builder.command()) {
                            started = it
                            self.cancel()
                        }
                    }
                }
            )
            r.run("-i in out")
        }
        job.join()

        val process = assertNotNull(started)
        assertTrue(process.waitFor(5, TimeUnit.SECONDS), "ffmpeg process ${process.pid()} is still alive")
    }

    @Test
    fun `missing binary gives -1`() = runBlocking {
        assertEquals(-1, runner(File(dir, "no-such-ffmpeg").path).run("-i in out"))
    }

    private suspend fun assertProcessDead() {
        val pid = pidFile.readText().trim().toLong()
        repeat(200) {
            if (ProcessHandle.of(pid).map { it.isAlive }.orElse(false).not()) return
            delay(10)
        }
        error("ffmpeg process $pid is still alive")
    }
}
