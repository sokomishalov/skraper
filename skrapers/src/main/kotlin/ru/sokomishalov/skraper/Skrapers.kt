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
@file:JvmName("Skrapers")
@file:Suppress("unused", "MemberVisibilityCanBePrivate")

package ru.sokomishalov.skraper

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.RetryingSkraperClient
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.client.jdk.JdkSkraperClient
import ru.sokomishalov.skraper.client.jdk.DefaultBlockingSkraperClient
import ru.sokomishalov.skraper.client.ktor.KtorSkraperClient
import ru.sokomishalov.skraper.client.okhttp.OkHttpSkraperClient
import ru.sokomishalov.skraper.client.spring.SpringReactiveSkraperClient
import ru.sokomishalov.skraper.internal.ffmpeg.FfmpegCliRunner
import ru.sokomishalov.skraper.internal.consts.DEFAULT_HEADERS
import ru.sokomishalov.skraper.internal.ffmpeg.FfmpegRunner
import ru.sokomishalov.skraper.internal.ffmpeg.buildFfmpegCommand
import ru.sokomishalov.skraper.internal.net.path
import ru.sokomishalov.skraper.internal.nio.looksLikeHtml
import ru.sokomishalov.skraper.internal.nio.toSafeExtension
import ru.sokomishalov.skraper.internal.nio.toSafeFileName
import ru.sokomishalov.skraper.model.*
import ru.sokomishalov.skraper.provider.bluesky.BlueskySkraper
import ru.sokomishalov.skraper.provider.coub.CoubSkraper
import ru.sokomishalov.skraper.provider.dzen.DzenSkraper
import ru.sokomishalov.skraper.provider.facebook.FacebookSkraper
import ru.sokomishalov.skraper.provider.flickr.FlickrSkraper
import ru.sokomishalov.skraper.provider.habr.HabrSkraper
import ru.sokomishalov.skraper.provider.hackernews.HackerNewsSkraper
import ru.sokomishalov.skraper.provider.ifunny.IFunnySkraper
import ru.sokomishalov.skraper.provider.instagram.InstagramSkraper
import ru.sokomishalov.skraper.provider.linkedin.LinkedinSkraper
import ru.sokomishalov.skraper.provider.mastodon.MastodonSkraper
import ru.sokomishalov.skraper.provider.ninegag.NinegagSkraper
import ru.sokomishalov.skraper.provider.odnoklassniki.OdnoklassnikiSkraper
import ru.sokomishalov.skraper.provider.pikabu.PikabuSkraper
import ru.sokomishalov.skraper.provider.pinterest.PinterestSkraper
import ru.sokomishalov.skraper.provider.rss.RssSkraper
import ru.sokomishalov.skraper.provider.soundcloud.SoundCloudSkraper
import ru.sokomishalov.skraper.provider.rutube.RutubeSkraper
import ru.sokomishalov.skraper.provider.substack.SubstackSkraper
import ru.sokomishalov.skraper.provider.reddit.RedditSkraper
import ru.sokomishalov.skraper.provider.telegram.TelegramSkraper
import ru.sokomishalov.skraper.provider.threads.ThreadsSkraper
import ru.sokomishalov.skraper.provider.tiktok.TikTokSkraper
import ru.sokomishalov.skraper.provider.tumblr.TumblrSkraper
import ru.sokomishalov.skraper.provider.twitch.TwitchSkraper
import ru.sokomishalov.skraper.provider.twitter.TwitterSkraper
import ru.sokomishalov.skraper.provider.vimeo.VimeoSkraper
import ru.sokomishalov.skraper.provider.vk.VkSkraper
import ru.sokomishalov.skraper.provider.weibo.WeiboSkraper
import ru.sokomishalov.skraper.provider.youtube.YoutubeSkraper
import java.io.File
import java.io.IOException
import java.util.*

object Skrapers {

    @Volatile
    var client: SkraperClient = initClient()

    @Volatile
    var providers: List<Skraper> = initSkrapers()

    @Volatile
    var ffmpegRunner: FfmpegRunner = initFfmpegRunner()

    /**
     * Config of the current [client] as set by [configure]; the default config until then.
     * Also gives `Skrapers.download` the proxy for ffmpeg.
     */
    @Volatile
    var clientConfig: SkraperClientConfig = SkraperClientConfig()
        internal set

    /**
     * Rebuilds [client] with [config] and wraps it in [RetryingSkraperClient], then rebuilds [providers] so they use the new client.
     *
     * The client type is the one picked automatically at startup (SPI client, else Ktor, OkHttp, Spring WebClient, JDK - first on the classpath).
     * It fails fast and changes nothing when that client cannot honour [config]:
     * - Ktor and Spring throw [UnsupportedOperationException] for a SOCKS proxy, Ktor also for proxy credentials.
     * - [OkHttpSkraperClient] and [JdkSkraperClient] support HTTP proxies with credentials and SOCKS proxies without them;
     *   they throw [UnsupportedOperationException] for an authenticated SOCKS proxy. Set [client] yourself to pick one.
     * - an SPI-provided [SkraperClient] cannot take a config: [IllegalStateException] unless [config] is the default one
     *   (then the SPI client is only wrapped with retries).
     *
     * A [client] or [providers] list assigned by hand is replaced. Calling it again rebuilds from scratch (no double wrapping).
     *
     * @param config proxy, timeouts and redirect policy
     * @param retries max attempts per request (1 = no retries)
     */
    @JvmStatic
    @JvmOverloads
    fun configure(config: SkraperClientConfig, retries: Int = 3) {
        val newClient = buildConfiguredClient(config, retries)
        synchronized(this) {
            clientConfig = config
            client = newClient
            providers = initSkrapers()
        }
    }

    internal fun buildConfiguredClient(
        config: SkraperClientConfig,
        retries: Int,
        spiClient: SkraperClient? = spi<SkraperClient>().firstOrNull()
    ): SkraperClient {
        require(retries >= 1) { "retries must be >= 1, was $retries" }
        val delegate = when {
            spiClient != null -> spiClient.also {
                check(config == SkraperClientConfig()) {
                    "Skrapers.configure cannot apply SkraperClientConfig to custom client ${it.javaClass.name}; configure it yourself"
                }
            }

            else -> autoDetectedClient(config)
        }
        return RetryingSkraperClient(delegate = delegate, maxAttempts = retries)
    }

    /**
     * @return list of all available skrapers
     */
    fun available(): List<Skraper> {
        return providers
    }

    /**
     * @param url posts/page/media url
     * @return skraper which supports this url or null if none of skrapers supports it
     */
    fun findSuitable(url: String): Skraper? {
        return providers.find { it.supports(url) }
    }

    /**
     * @param url posts url
     * @return flow of posts
     */
    fun getPosts(url: String): Flow<Post> {
        return when (val skraper = findSuitable(url)) {
            null -> emptyFlow()
            is UrlSkraper -> skraper.getPostsByUrl(url)
            else -> skraper.getPosts(url.path)
        }
    }

    /**
     * @param url page url
     * @return page info
     */
    suspend fun getPageInfo(url: String): PageInfo? {
        return when (val skraper = findSuitable(url)) {
            null -> null
            is UrlSkraper -> skraper.getPageInfoByUrl(url)
            else -> skraper.getPageInfo(url.path)
        }
    }

    /**
     * Convert provider relative media to downloadable media
     * @param media item to resolve
     * @return media with direct link
     */
    suspend fun resolve(media: Media): Media {
        return when {
            // direct media url
            media.url
                .path
                .substringAfterLast("/")
                .substringAfterLast(".", "")
                .isNotEmpty() -> media

            // otherwise
            else -> {
                findSuitable(media.url)
                    ?.resolve(media)
                    ?.run {
                        when {
                            url != media.url -> resolve(media = this)
                            else -> when (media) {
                                is Image -> media.copy(url = url)
                                is Video -> media.copy(url = url)
                                is Audio -> media.copy(url = url)
                                is UnknownMedia -> media.copy(url = url)
                            }
                        }
                    }
                    ?: media
            }
        }
    }

    /**
     * Downloads media
     *
     * The file is always created directly in [destDir]: [filename] is sanitized (chars other than Unicode letters, combining marks, digits and `._-` become `_`, the name is capped at 200 UTF-8 bytes,
     * `.`/`..`/empty become `media`) and the extension from the media url is kept only when it is 1-8 letters/digits,
     * else a per-type default is used (png, mp4, mp3, bin). HLS (`m3u8`) and `webm` media are converted to mp4 by [ffmpegRunner].
     *
     * @param media item to download
     * @param destDir destination directory for media
     * @param filename custom destination file name without extension
     * @param headers extra request headers (e.g. `User-Agent`, `Referer`) for the media request; ffmpeg gets them via `-headers`
     * @throws IOException on a failed request, an HTML page instead of media, a non-zero ffmpeg exit (the partial file is removed),
     *   HLS/webm over a SOCKS proxy (ffmpeg can't use it), or a target that would resolve outside [destDir] (e.g. a symlink)
     */
    suspend fun download(
        media: Media,
        destDir: File,
        filename: String = media.extractFileNameWithoutExtension(),
        headers: Map<String, String> = emptyMap()
    ): File {
        val resolved = resolve(media)
        val extension = resolved.extractFileExtension()
        val safeName = filename.toSafeFileName()

        destDir.mkdirs()

        return when (extension) {
            // m3u8 download and convert to mp4 with ffmpeg
            "m3u8" -> convertWithFfmpeg(
                media = resolved,
                output = destDir.childFile("$safeName.mp4"),
                extra = listOf("-c", "copy", "-bsf:a", "aac_adtstoasc"),
                headers = headers
            )

            // webm download and convert to mp4 with ffmpeg
            "webm" -> convertWithFfmpeg(
                media = resolved,
                output = destDir.childFile("$safeName.mp4"),
                extra = listOf("-strict", "experimental"),
                headers = headers
            )

            // otherwise try to download as is
            else -> {
                val destFile = destDir.childFile("$safeName.$extension")
                val requestHeaders = DEFAULT_HEADERS.filterKeys { default -> headers.keys.none { it.equals(default, ignoreCase = true) } } + headers
                client.download(HttpRequest(url = resolved.url, headers = requestHeaders), destFile = destFile)
                if (resolved !is UnknownMedia && destFile.exists() && destFile.looksLikeHtml()) {
                    destFile.delete()
                    throw IOException("${resolved.url} returned an HTML page, not media")
                }
                destFile
            }
        }
    }

    private suspend fun convertWithFfmpeg(media: Media, output: File, extra: List<String>, headers: Map<String, String>): File {
        val proxy = clientConfig.proxy
        // ffmpeg has no SOCKS support for http(s) inputs: it would silently connect directly
        if (proxy != null && proxy.type == ProxyType.SOCKS) throw IOException("HLS/webm download over a SOCKS proxy is not supported")

        val cmd = buildFfmpegCommand(
            input = media.url,
            output = output.absolutePath,
            extra = extra,
            proxy = proxy,
            headers = headers
        )

        val runner = ffmpegRunner
        val (exitCode, log) = try {
            // the built-in runner also reports ffmpeg's output; a custom (SPI) runner only its exit code
            if (runner.javaClass == FfmpegCliRunner::class.java) {
                (runner as FfmpegCliRunner).execute(cmd).let { it.exitCode to it.output }
            } else {
                runner.run(cmd) to ""
            }
        } catch (e: Throwable) {
            output.delete()
            throw e
        }

        if (exitCode != 0) {
            output.delete()
            val tail = log.trim().takeLast(MAX_FFMPEG_ERROR_CHARS)
            throw IOException("ffmpeg exited with $exitCode for ${media.url}" + if (tail.isNotEmpty()) ": $tail" else "")
        }
        return output
    }

    /**
     * [name] in this directory; throws when it would resolve elsewhere (e.g. an existing symlink pointing outside).
     */
    private fun File.childFile(name: String): File {
        val file = File(absoluteFile, name)
        if (file.canonicalFile.parentFile != canonicalFile) throw IOException("Refusing to write $name outside $this")
        return file
    }

    private fun Media.extractFileExtension(): String {
        val extension = url.path.substringAfterLast("/").substringAfterLast(".", "").toSafeExtension()

        return extension ?: when (this) {
            is Image -> "png"
            is Video -> "mp4"
            is Audio -> "mp3"
            is UnknownMedia -> "bin"
        }
    }

    private fun Media.extractFileNameWithoutExtension(): String {
        return url
            .path
            .substringAfterLast("/")
            .substringBeforeLast(".")
    }

    private fun initSkrapers(): List<Skraper> {
        val spiSkrapers = spi<Skraper>()

        val knownSkrapers = listOf(
            FacebookSkraper(client),
            InstagramSkraper(client),
            TwitterSkraper(client),
            YoutubeSkraper(client),
            TikTokSkraper(client),
            TelegramSkraper(client),
            TwitchSkraper(client),
            RedditSkraper(client),
            NinegagSkraper(client),
            PinterestSkraper(client),
            FlickrSkraper(client),
            TumblrSkraper(client),
            IFunnySkraper(client),
            VkSkraper(client),
            PikabuSkraper(client),
            VimeoSkraper(client),
            OdnoklassnikiSkraper(client),
            CoubSkraper(client),
            // new host-specific providers go here; MastodonSkraper and RssSkraper (domain-less, shape-based supports()) must stay the LAST two
            BlueskySkraper(client),
            HackerNewsSkraper(client),
            SubstackSkraper(client),
            HabrSkraper(client),
            DzenSkraper(client),
            RutubeSkraper(client),
            LinkedinSkraper(client),
            SoundCloudSkraper(client),
            WeiboSkraper(client),
            ThreadsSkraper(client),
            MastodonSkraper(client),
            RssSkraper(client),
        )

        return spiSkrapers + knownSkrapers
    }

    private fun initClient(): SkraperClient {
        return spi<SkraperClient>().firstOrNull() ?: autoDetectedClient(config = null)
    }

    /**
     * @param config null keeps the no-arg constructors used before [configure] existed
     */
    private fun autoDetectedClient(config: SkraperClientConfig?): SkraperClient {
        return when {
            classPathCheck("io.ktor.client.HttpClient") -> config?.let { KtorSkraperClient(it) } ?: KtorSkraperClient()
            classPathCheck("okhttp3.OkHttpClient") -> config?.let { OkHttpSkraperClient(it) } ?: OkHttpSkraperClient()
            classPathCheck("org.springframework.web.reactive.function.client.WebClient", "org.springframework.context.SmartLifecycle", "kotlinx.coroutines.reactor.ReactorContext") -> config?.let { SpringReactiveSkraperClient(it) } ?: SpringReactiveSkraperClient()
            else -> config?.let { JdkSkraperClient(it) } ?: DefaultBlockingSkraperClient
        }
    }

    private fun initFfmpegRunner(): FfmpegRunner {
        val spiFfmpegRunner = spi<FfmpegRunner>().firstOrNull()
        return spiFfmpegRunner ?: FfmpegCliRunner()
    }

    private const val MAX_FFMPEG_ERROR_CHARS = 1000

    private inline fun <reified T> spi(): List<T> = ServiceLoader.load(T::class.java)?.toList().orEmpty()

    private fun classPathCheck(vararg classes: String): Boolean = runCatching { classes.forEach { Class.forName(it) } }.isSuccess
}
