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
package ru.sokomishalov.skraper.mcp

import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.annotation.JsonSubTypes
import com.fasterxml.jackson.annotation.JsonTypeInfo
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.model.Audio
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.UnknownMedia
import ru.sokomishalov.skraper.model.Video
import java.io.File
import java.net.URLDecoder
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset

internal const val DEFAULT_LIMIT = 20
internal const val MAX_LIMIT = 100

/**
 * Text of one tool call: JSON on success, a human-readable message when [isError].
 */
internal data class ToolOutput(val text: String, val isError: Boolean = false)

/**
 * The skraper MCP tools as plain suspend functions, plus [register] that exposes them on an MCP [Server].
 *
 * Every function returns a [ToolOutput] and never throws (except on cancellation): failures become error results.
 */
internal object SkraperTools {

    private val mapper = jacksonObjectMapper()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
        .disable(SerializationFeature.WRITE_DURATIONS_AS_TIMESTAMPS)
        .setDefaultPropertyInclusion(JsonInclude.Include.NON_NULL)
        .addMixIn(Media::class.java, MediaTypeMixin::class.java)

    fun listProviders(): ToolOutput = tool("list providers") {
        val providers = Skrapers.available().map { mapOf("name" to it.providerName()) }
        ok(mapper.writeValueAsString(providers))
    }

    suspend fun getPosts(url: String, limit: Int = DEFAULT_LIMIT, since: String? = null): ToolOutput = tool("get posts from $url") {
        val sinceInstant = since?.takeIf { it.isNotBlank() }?.let {
            runCatching { parseSince(it) }.getOrElse { e -> return@tool error(e.message.orEmpty()) }
        }
        Skrapers.findSuitable(url) ?: return@tool noProvider(url)
        val posts = Skrapers.getPosts(url).takeSince(sinceInstant).take(clampLimit(limit)).toList()
        ok(mapper.writeValueAsString(posts))
    }

    suspend fun getPageInfo(url: String): ToolOutput = tool("get page info from $url") {
        Skrapers.findSuitable(url) ?: return@tool noProvider(url)
        val info = Skrapers.getPageInfo(url) ?: return@tool error("No page info found for $url")
        ok(mapper.writeValueAsString(info))
    }

    suspend fun resolveMedia(url: String, type: String? = null): ToolOutput = tool("resolve media $url") {
        val media = mediaOf(url, type) ?: return@tool invalidType(type)
        ok(mapper.writerFor(Media::class.java).writeValueAsString(Skrapers.resolve(media)))
    }

    suspend fun downloadMedia(url: String, dir: String, type: String? = null): ToolOutput = tool("download media $url") {
        if (dir.isBlank() || !File(dir).isAbsolute) return@tool error("dir must be an absolute directory path, was '$dir'")
        val destDir = File(dir)
        if (!destDir.isDirectory && !destDir.mkdirs()) return@tool error("Cannot create directory $dir")
        val media = mediaOf(url, type) ?: return@tool invalidType(type)

        val canonicalDir = destDir.canonicalFile
        val name = reserveFileName(canonicalDir, mediaFileName(url))
        try {
            val file = Skrapers.download(media = media, destDir = canonicalDir, filename = name).canonicalFile
            when {
                file.parentFile != canonicalDir -> error("Download of $url resolved outside $canonicalDir: $file")
                file.isFile && file.length() > 0 -> ok(mapper.writeValueAsString(mapOf("path" to file.path, "size" to file.length())))
                // ffmpeg failures throw in Skrapers.download; an empty result is still possible (e.g. an empty response body)
                else -> error("Download of $url produced no file at $file (HLS/webm media need ffmpeg on PATH)")
            }
        } finally {
            releaseFileName(canonicalDir, name)
        }
    }

    fun register(server: Server) {
        server.addTool(
            name = "list_providers",
            description = "Lists the supported sources (social networks, blogs, video sites). Any public page URL of these sites can be passed to the other tools.",
            inputSchema = ToolSchema(properties = JsonObject(emptyMap())),
            toolAnnotations = READ_ONLY,
        ) {
            listProviders().toResult()
        }
        server.addTool(
            name = "get_posts",
            description = "Fetches the latest posts of a public page (user, channel, community, tag, feed) by its URL, newest first, as a JSON array " +
                    "of {id, text, publishedAt, statistics, media, url, author}.",
            inputSchema = schema(
                required = listOf("url"),
                "url" to stringProperty("Page URL, e.g. https://www.youtube.com/@NASA or https://news.ycombinator.com/submitted?id=pg"),
                "limit" to buildJsonObject {
                    put("type", "integer")
                    put("description", "Max number of posts, $DEFAULT_LIMIT by default, at most $MAX_LIMIT")
                    put("minimum", 1)
                    put("maximum", MAX_LIMIT)
                    put("default", DEFAULT_LIMIT)
                },
                "since" to stringProperty("Only posts published at or after this ISO-8601 date or instant, e.g. 2026-12-01 or 2026-12-01T10:00:00Z; stops at the first older post"),
            ),
            toolAnnotations = READ_ONLY,
        ) { request ->
            val url = request.string("url") ?: return@addTool missing("url")
            val limit = request.argument("limit")?.let { it.toIntOrNull() ?: return@addTool error("limit must be an integer").toResult() } ?: DEFAULT_LIMIT
            getPosts(url, limit, request.string("since")).toResult()
        }
        server.addTool(
            name = "get_page_info",
            description = "Fetches profile info of a public page by its URL as JSON: nick, name, description, statistics (posts, followers, following), avatar, cover.",
            inputSchema = schema(required = listOf("url"), "url" to stringProperty("Page URL")),
            toolAnnotations = READ_ONLY,
        ) { request ->
            val url = request.string("url") ?: return@addTool missing("url")
            getPageInfo(url).toResult()
        }
        server.addTool(
            name = "resolve_media",
            description = "Turns a media page URL (e.g. a video page from a post's media) into a direct downloadable URL. Returns the media as JSON {type, url, ...}; " +
                    "the URL is returned unchanged when it is already direct or cannot be resolved.",
            inputSchema = schema(required = listOf("url"), "url" to stringProperty("Media or media page URL"), "type" to MEDIA_TYPE_PROPERTY),
            toolAnnotations = READ_ONLY,
        ) { request ->
            val url = request.string("url") ?: return@addTool missing("url")
            resolveMedia(url, request.string("type")).toResult()
        }
        server.addTool(
            name = "download_media",
            description = "Resolves and downloads a media URL into a local directory (created if missing). Returns JSON {path, size} of the saved file. " +
                    "HLS (m3u8) and webm videos need ffmpeg on PATH.",
            inputSchema = schema(
                required = listOf("url", "dir"),
                "url" to stringProperty("Media or media page URL"),
                "dir" to stringProperty("Absolute path of the destination directory"),
                "type" to MEDIA_TYPE_PROPERTY,
            ),
            toolAnnotations = ToolAnnotations(readOnlyHint = false, destructiveHint = false, openWorldHint = true),
        ) { request ->
            val url = request.string("url") ?: return@addTool missing("url")
            val dir = request.string("dir") ?: return@addTool missing("dir")
            downloadMedia(url, dir, request.string("type")).toResult()
        }
    }

    private inline fun tool(action: String, block: () -> ToolOutput): ToolOutput {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: VirtualMachineError) {
            throw e
        } catch (e: Throwable) {
            error("Failed to $action: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Base names (without extension) picked by downloads still running, so two concurrent calls never pick the same file. */
    private val reservedNames = mutableSetOf<File>()

    /**
     * [base], or `base_1`, `base_2`, … : the first name with no existing `name.*` file in [dir] (the extension is only known after resolving)
     * and not reserved by a running download. Never overwrites a file.
     */
    internal fun reserveFileName(dir: File, base: String): String = synchronized(reservedNames) {
        val taken = dir.list().orEmpty().map { it.substringBeforeLast(".") }.toSet()
        val name = generateSequence(0) { it + 1 }
            .map { n -> if (n == 0) base else "${base}_$n" }
            .first { it !in taken && File(dir, it) !in reservedNames }
        val target = File(dir, name).canonicalFile
        check(target.parentFile == dir.canonicalFile) { "File name $name escapes $dir" }
        reservedNames += File(dir, name)
        name
    }

    private fun releaseFileName(dir: File, name: String) = synchronized(reservedNames) {
        reservedNames -= File(dir, name)
    }

    private fun ok(json: String) = ToolOutput(json)
    private fun error(message: String) = ToolOutput(message, isError = true)
    private fun noProvider(url: String) = error("No provider supports $url")
    private fun invalidType(type: String?) = error("type must be one of image, video, audio, was '$type'")
    private fun missing(name: String) = error("Missing required argument: $name").toResult()

    private fun ToolOutput.toResult() = CallToolResult(content = listOf(TextContent(text)), isError = isError)

    /**
     * Video by default: page URLs that need resolving are almost always videos; direct URLs are kept as they are anyway.
     */
    private fun mediaOf(url: String, type: String?): Media? = when (type?.trim()?.lowercase()) {
        null, "", "video" -> Video(url)
        "image" -> Image(url)
        "audio" -> Audio(url)
        else -> null
    }

    private fun Any.providerName(): String = javaClass.simpleName.removeSuffix("Skraper").lowercase().ifEmpty { javaClass.name }

    private fun CallToolRequest.argument(name: String): String? = (arguments?.get(name) as? JsonPrimitive)?.contentOrNull
    private fun CallToolRequest.string(name: String): String? = argument(name)?.takeIf { it.isNotBlank() }

    private fun stringProperty(description: String) = buildJsonObject {
        put("type", "string")
        put("description", description)
    }

    private fun schema(required: List<String>, vararg properties: Pair<String, JsonObject>) = ToolSchema(
        properties = JsonObject(properties.toMap()),
        required = required,
    )

    private val READ_ONLY = ToolAnnotations(readOnlyHint = true, openWorldHint = true)

    private val MEDIA_TYPE_PROPERTY = buildJsonObject {
        put("type", "string")
        put("enum", buildJsonArray { listOf("image", "video", "audio").forEach { add(JsonPrimitive(it)) } })
        put("description", "Media type, video by default")
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
    @JsonSubTypes(
        JsonSubTypes.Type(Image::class, name = "image"),
        JsonSubTypes.Type(Video::class, name = "video"),
        JsonSubTypes.Type(Audio::class, name = "audio"),
        JsonSubTypes.Type(UnknownMedia::class, name = "unknown"),
    )
    private abstract class MediaTypeMixin
}

/**
 * Safe file name (without extension) unique per URL: the sanitized last path segment (or `media`) plus 8 hex chars of the URL's SHA-256,
 * so `watch?v=a` and `watch?v=b` never collide. Only `[A-Za-z0-9_-]` survive, so it can't contain separators or `..`.
 */
internal fun mediaFileName(url: String): String {
    val withoutQuery = url.substringBefore("#").substringBefore("?")
    val path = if ("://" in withoutQuery) withoutQuery.substringAfter("://").substringAfter("/", "") else withoutQuery
    val segment = path.trimEnd('/').substringAfterLast("/")
    val decoded = runCatching { URLDecoder.decode(segment.replace("+", "%2B"), "UTF-8") }.getOrDefault(segment)
    val stem = decoded.substringBeforeLast(".")
        .replace(Regex("[^A-Za-z0-9_-]+"), "_")
        .trim('_', '-')
        .take(60)
        .ifEmpty { "media" }
    val hash = MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) }.take(8)
    return "$stem-$hash"
}

internal fun clampLimit(limit: Int): Int = limit.coerceIn(1, MAX_LIMIT)

/**
 * ISO-8601 instant, offset date-time, local date-time or date (UTC).
 */
internal fun parseSince(value: String): Instant {
    val v = value.trim()
    return runCatching { Instant.parse(v) }
        .recoverCatching { OffsetDateTime.parse(v).toInstant() }
        .recoverCatching { LocalDateTime.parse(v).toInstant(ZoneOffset.UTC) }
        .recoverCatching { LocalDate.parse(v).atStartOfDay().toInstant(ZoneOffset.UTC) }
        .getOrElse { throw IllegalArgumentException("Invalid since value '$value', expected ISO-8601 date or instant, e.g. 2026-12-01") }
}

/**
 * Stops at the first post older than [since]; posts without date pass.
 */
internal fun Flow<Post>.takeSince(since: Instant?): Flow<Post> {
    if (since == null) return this
    return takeWhile { post -> post.publishedAt?.isBefore(since) != true }
}
