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
@file:JvmName("Main")

package ru.sokomishalov.skraper.cli

import com.github.ajalt.mordant.rendering.TextColors.*
import com.github.ajalt.mordant.terminal.Terminal
import com.xenomachina.argparser.ArgParser
import com.xenomachina.argparser.SystemExitException
import com.xenomachina.argparser.mainBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import me.tongfei.progressbar.ProgressBar
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.model.Post
import java.io.File
import java.time.Instant
import java.time.LocalDateTime.now
import java.time.format.DateTimeFormatter.ofPattern
import java.util.*
import java.util.concurrent.Executors
import kotlin.system.exitProcess
import kotlin.text.Charsets.UTF_8

private const val EXIT_FAILURE = 1
private const val EXIT_BAD_ARGS = 2

/**
 * Exit codes: 0 success, 1 failure (including any media download failure), 2 bad arguments.
 * Stdout carries only the requested data when `-o -` is used, everything else goes to stderr.
 */
fun main(args: Array<String>) {
    mainBody(columns = 100) { runCli(args) }
}

private fun runCli(args: Array<String>): Nothing {
    val parsedArgs = ArgParser(args = args.ifEmpty { arrayOf("--help") }).parseInto(::Args)

    val request = try {
        parsedArgs.toRequest()
    } catch (e: IllegalArgumentException) {
        throw SystemExitException(e.message ?: "Invalid arguments", EXIT_BAD_ARGS)
    } catch (e: UnsupportedOperationException) {
        throw SystemExitException(e.message ?: "Unsupported option", EXIT_BAD_ARGS)
    } catch (e: IllegalStateException) {
        throw SystemExitException(e.message ?: "Unsupported option", EXIT_BAD_ARGS)
    }

    val exitCode = try {
        log { "$toolName started" }
        val code = run(request, parsedArgs)
        log { "$toolName finished" }
        code
    } catch (e: Throwable) {
        log { red("Failed: ${e.message ?: e.toString()}") }
        EXIT_FAILURE
    }

    System.out.flush()
    exitProcess(exitCode)
}

private class Request(
    val target: Target,
    val skraper: Skraper,
    val since: Instant?,
)

private fun Args.toRequest(): Request {
    val since = since?.let { parseSince(it) }
    val config = buildClientConfig(proxy, timeout)
    require(!(onlyMedia && toStdout)) { "--media-only needs a directory, it cannot be combined with stdout output" }
    require(!(onlyMedia && info)) { "--media-only cannot be combined with --info" }
    require(!info || outputType != Serialization.CSV) { "--info does not support csv output, use log, json, xml or yaml" }

    // rebuilds the providers, so targets must be resolved afterwards
    Skrapers.configure(config)

    val target = resolveTarget(targets[0], targets.getOrNull(1))
    val skraper = when (target) {
        is Target.ByProvider -> target.skraper
        is Target.ByUrl -> requireNotNull(Skrapers.findSuitable(target.url)) { "No skraper supports url ${target.url}" }
    }
    return Request(target, skraper, since)
}

private fun run(request: Request, parsedArgs: Args): Int {
    return when {
        parsedArgs.info -> request.persistInfo(parsedArgs)
        else -> {
            val posts = request.fetchPosts(parsedArgs)
            when {
                parsedArgs.onlyMedia -> request.persistMedia(posts, parsedArgs)
                else -> request.persistMeta(posts, parsedArgs)
            }
        }
    }
}

private fun Request.fetchPosts(parsedArgs: Args): List<Post> = runBlocking {
    ProgressBar(t.render(yellow("Fetching posts")), parsedArgs.limit.toLong()).use { pb ->
        when (target) {
            is Target.ByUrl -> Skrapers.getPosts(target.url)
            is Target.ByProvider -> skraper.getPosts(target.requestPath)
        }
            .takeSince(since)
            .take(parsedArgs.limit)
            .onEach { pb.step() }
            .toList()
    }
}

private fun Request.persistInfo(parsedArgs: Args): Int {
    val info = runBlocking {
        when (target) {
            is Target.ByUrl -> Skrapers.getPageInfo(target.url)
            is Target.ByProvider -> skraper.getPageInfo(target.requestPath)
        }
    }
    if (info == null) {
        log { red("No page info found") }
        return EXIT_FAILURE
    }
    write(parsedArgs.outputType.serializeInfo(info), parsedArgs, suffix = "info")
    return 0
}

private fun Request.persistMedia(posts: List<Post>, parsedArgs: Args): Int {
    val root = when {
        parsedArgs.output.isFile -> parsedArgs.output.parentFile.absolutePath
        else -> parsedArgs.output.absolutePath
    }
    val targetDir = File("${root}/${skraper.provider}/${slug()}").apply { mkdirs() }

    val executor = Executors.newFixedThreadPool(parsedArgs.threads)
    try {
        val results = ProgressBar(t.render(yellow("Fetching media")), posts.sumOf { it.media.size }.toLong()).use { pb ->
            runBlocking(context = executor.asCoroutineDispatcher()) {
                posts.flatMap { post ->
                    post.media.mapIndexed { index, media ->
                        async {
                            runCatchingCancellable {
                                Skrapers.download(
                                    media = media,
                                    destDir = targetDir,
                                    filename = when (post.media.size) {
                                        1 -> post.id
                                        else -> "${post.id}_${index + 1}"
                                    }
                                )
                            }.onSuccess { path ->
                                log { "${media.url} data has been written to ${cyan(path.absolutePath)}" }
                                pb.step()
                            }.onFailure { thr ->
                                log { "Cannot download ${media.url} , Reason: ${red(thr.toString())}" }
                            }
                        }
                    }
                }.awaitAll()
            }
        }
        val failed = results.count { it.isFailure }
        if (failed > 0) log { red("$failed of ${results.size} media downloads failed") }
        return if (failed > 0) EXIT_FAILURE else 0
    } finally {
        executor.shutdown()
    }
}

/**
 * Like [runCatching], but a [CancellationException] is rethrown, so a cancelled download is never reported as failed
 * and cancellation still reaches the enclosing scope.
 */
internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> {
    return try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }
}

private fun Request.persistMeta(posts: List<Post>, parsedArgs: Args): Int {
    write(with(parsedArgs.outputType) { posts.serialize() }, parsedArgs, suffix = null)
    return 0
}

private fun Request.write(content: String, parsedArgs: Args, suffix: String?) {
    if (parsedArgs.toStdout) {
        System.out.write((content + "\n").toByteArray(UTF_8))
        System.out.flush()
        return
    }

    val fileToWrite = when {
        parsedArgs.output.isFile -> parsedArgs.output
        else -> {
            val root = parsedArgs.output.absolutePath
            val now = now().format(ofPattern("ddMMyyyy'_'hhmmss"))
            val ext = parsedArgs.outputType.extension
            val name = listOfNotNull(slug(), suffix).joinToString("_")

            File("${root}/${skraper.provider}/${name}_${now}.${ext}")
        }
    }

    fileToWrite
        .apply { parentFile.mkdirs() }
        .writeText(text = content, charset = UTF_8)

    if (parsedArgs.outputType == Serialization.LOG) println(content)
    log { "Data has been written to ${cyan(fileToWrite.path)}" }
}

private fun Request.slug(): String = when (target) {
    is Target.ByProvider -> target.path
    is Target.ByUrl -> target.url
        .substringAfter("://")
        .replace(Regex("[^A-Za-z0-9._-]+"), "_")
        .trim('_')
        .take(100)
}

private fun extractCurrentVersion(): String? {
    return runCatching {
        Properties()
            .apply { load(ClassLoader.getSystemResourceAsStream("git.properties")) }
            .getProperty("git.build.version")
    }.getOrNull()
}

private val toolName get() = "${green("Skraper")}${extractCurrentVersion()?.let { " ${magenta(it)}" }.orEmpty()}"

/**
 * Logs always go to stderr, so stdout stays clean for data.
 */
private inline fun log(msg: () -> String) = t.println(msg(), stderr = true)

@JvmField
val t = Terminal()
