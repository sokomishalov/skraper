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
@file:Suppress("BlockingMethodInNonBlockingContext")

package ru.sokomishalov.skraper.internal.ffmpeg

import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.time.Duration
import kotlin.concurrent.thread


/**
 * Runs the `ffmpeg` binary from `PATH`.
 *
 * `cmd` is split into arguments on whitespace; double-quoted parts stay one argument (see [splitFfmpegArgs]),
 * so values with spaces, such as `-headers`, survive.
 *
 * ffmpeg runs with `-nostdin -y -loglevel error`, so it never waits for input or an overwrite prompt. Its output (stdout and stderr)
 * is drained into a bounded buffer and never reaches this process' stdout. A `-http_proxy <url>` pair in `cmd` is passed
 * through the `http_proxy` environment variable instead, so proxy credentials don't show up in the process list.
 * On timeout or coroutine cancellation the process is killed; a timeout returns -1, a cancellation is rethrown.
 *
 * @author sokomishalov
 */
open class FfmpegCliRunner internal constructor(
    private val processTimeout: Duration,
    private val processLivenessCheckInterval: Duration,
    private val executable: String,
    private val startProcess: (ProcessBuilder) -> Process = ProcessBuilder::start,
) : FfmpegRunner {

    @JvmOverloads
    constructor(
        processTimeout: Duration = Duration.ofHours(1),
        processLivenessCheckInterval: Duration = Duration.ofMillis(100),
    ) : this(processTimeout, processLivenessCheckInterval, "ffmpeg")

    init {
        checkFfmpegExistence()
    }

    override suspend fun run(cmd: String): Int = execute(cmd).exitCode

    /**
     * Like [run], also returning the tail of ffmpeg's output for error messages.
     */
    internal suspend fun execute(cmd: String): FfmpegResult {
        val (args, httpProxy) = splitFfmpegArgs(cmd).extractHttpProxy()
        val builder = ProcessBuilder(listOf(executable) + QUIET_ARGS + args).redirectErrorStream(true)
        if (httpProxy != null) {
            builder.environment().apply {
                put("http_proxy", httpProxy)
                // the proxy was configured explicitly: an inherited no_proxy must not let ffmpeg bypass it
                remove("no_proxy")
                remove("NO_PROXY")
            }
        }

        // set as soon as the process exists: a cancellation can land after start() but before withContext returns it
        var started: Process? = null
        try {
            val process = try {
                withContext(IO) { startProcess(builder).also { started = it } }
            } catch (e: IOException) {
                return FfmpegResult(-1, e.message.orEmpty())
            }

            val output = OutputTail(MAX_OUTPUT_CHARS)
            val drainer = thread(isDaemon = true, name = "ffmpeg-output-drainer") { output.drain(process.inputStream) }

            val finished = withTimeoutOrNull(processTimeout.toMillis()) {
                while (process.isAlive) delay(processLivenessCheckInterval.toMillis())
            }
            if (finished == null) {
                process.destroyForcibly()
                drainer.join(DRAIN_JOIN_MILLIS)
                return FfmpegResult(-1, "ffmpeg timed out after $processTimeout\n$output")
            }

            drainer.join(DRAIN_JOIN_MILLIS)
            return FfmpegResult(process.exitValue(), output.toString())
        } catch (e: Throwable) {
            // cancellation included, also during start: never leave ffmpeg running
            started?.destroyForcibly()
            throw e
        }
    }

    private fun checkFfmpegExistence() {
        GlobalScope.launch {
            val code = run("-version")
            if (code != 0) {
                // stderr: stdout may be a protocol channel (MCP) or carry data (CLI `-o -`)
                System.err.println("`ffmpeg` is not present in OS, some functions may work unreliably")
            }
        }
    }

    private companion object {
        val QUIET_ARGS = listOf("-nostdin", "-y", "-loglevel", "error")
        const val MAX_OUTPUT_CHARS = 4096
        const val DRAIN_JOIN_MILLIS = 1000L
    }
}

internal class FfmpegResult(val exitCode: Int, val output: String)

/**
 * Removes every `-http_proxy <url>` pair, returning the remaining args and the last proxy url.
 */
private fun List<String>.extractHttpProxy(): Pair<List<String>, String?> {
    val rest = mutableListOf<String>()
    var proxy: String? = null
    var i = 0
    while (i < size) {
        if (this[i] == "-http_proxy" && i + 1 < size) {
            proxy = this[i + 1]
            i += 2
        } else {
            rest += this[i]
            i++
        }
    }
    return rest to proxy
}

/**
 * Keeps the last [maxChars] chars written by a process.
 */
private class OutputTail(private val maxChars: Int) {
    private val buffer = StringBuilder()

    fun drain(input: InputStream) {
        try {
            input.reader().use { reader ->
                val chunk = CharArray(8192)
                while (true) {
                    val n = reader.read(chunk)
                    if (n < 0) break
                    synchronized(buffer) {
                        buffer.append(chunk, 0, n)
                        if (buffer.length > maxChars * 2) buffer.delete(0, buffer.length - maxChars)
                    }
                }
            }
        } catch (_: IOException) {
            // stream closed because the process was killed
        }
    }

    override fun toString(): String = synchronized(buffer) { buffer.takeLast(maxChars).toString() }
}
