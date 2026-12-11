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


/**
 * Runs ffmpeg for HLS/webm downloads; pluggable through `ServiceLoader` or `Skrapers.ffmpegRunner`.
 *
 * @author sokomishalov
 */
fun interface FfmpegRunner {

    /**
     * @param cmd ffmpeg arguments (without the binary), split as [splitFfmpegArgs] does; with an HTTP proxy configured it
     *   contains `-http_proxy http://[user:password@]host:port`, so don't log it
     * @return the exit code: anything but 0 makes `Skrapers.download` fail and delete the partial output
     */
    suspend fun run(cmd: String): Int

}