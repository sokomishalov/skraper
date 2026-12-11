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
package ru.sokomishalov.skraper

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.parallel.Isolated
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.ProxyConfig
import ru.sokomishalov.skraper.client.ProxyType
import ru.sokomishalov.skraper.client.RetryingSkraperClient
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.SkraperClientConfig
import ru.sokomishalov.skraper.internal.ffmpeg.FfmpegRunner
import ru.sokomishalov.skraper.internal.ffmpeg.buildFfmpegCommand
import ru.sokomishalov.skraper.internal.ffmpeg.splitFfmpegArgs
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.UnknownMedia
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.facebook.FacebookSkraper
import ru.sokomishalov.skraper.provider.mastodon.MastodonSkraper
import ru.sokomishalov.skraper.provider.threads.ThreadsSkraper
import ru.sokomishalov.skraper.provider.tiktok.TikTokSkraper
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Duration

/**
 * Mutates the [Skrapers] singleton, so it runs isolated from the (concurrent) provider tests and restores the state in `finally`.
 */
@Isolated
class SkrapersTest {

    private open class RecordingSkraper : Skraper {
        val calls = mutableListOf<String>()
        override fun getPosts(path: String): Flow<Post> = emptyFlow<Post>().also { calls += "path:$path" }
        override suspend fun getPageInfo(path: String): PageInfo? = null.also { calls += "pageInfoPath:$path" }
        override fun supports(url: String): Boolean = true
        override suspend fun resolve(media: Media): Media = media
    }

    private class RecordingUrlSkraper : RecordingSkraper(), UrlSkraper {
        override fun getPostsByUrl(url: String): Flow<Post> = emptyFlow<Post>().also { calls += "url:$url" }
        override suspend fun getPageInfoByUrl(url: String): PageInfo? = PageInfo(nick = "n").also { calls += "pageInfoUrl:$url" }
    }

    private class StubClient : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = HttpResponse()
    }

    private val proxyHttp = ProxyConfig(ProxyType.HTTP, "proxy.local", 3128, "us er", "p@ss:w")

    @Test
    fun `buildFfmpegCommand adds http_proxy before -i`() {
        val cmd = buildFfmpegCommand("https://cdn/x.m3u8", "/tmp/out.mp4", listOf("-c", "copy"), proxyHttp, emptyMap())

        val proxyIdx = cmd.indexOf("-http_proxy http://us%20er:p%40ss%3Aw@proxy.local:3128")
        assertTrue(proxyIdx >= 0, cmd)
        assertTrue(proxyIdx < cmd.indexOf("-i "), cmd)
        assertEquals(
            listOf("-http_proxy", "http://us%20er:p%40ss%3Aw@proxy.local:3128", "-i", "https://cdn/x.m3u8", "-c", "copy", "/tmp/out.mp4"),
            splitFfmpegArgs(cmd)
        )
    }

    @Test
    fun `buildFfmpegCommand skips SOCKS proxy`() {
        val cmd = buildFfmpegCommand("https://cdn/x.m3u8", "/tmp/out.mp4", emptyList(), ProxyConfig(ProxyType.SOCKS, "h", 1080), emptyMap())

        assertFalse(cmd.contains("-http_proxy"), cmd)
        assertEquals("-i https://cdn/x.m3u8 /tmp/out.mp4", cmd)
    }

    @Test
    fun `buildFfmpegCommand passes headers as one argument before -i`() {
        val headers = linkedMapOf("User-Agent" to "Mozilla/5.0 (X11; Linux)", "Referer" to "https://site/a \"b\"")
        val cmd = buildFfmpegCommand("https://cdn/x.m3u8", "/tmp/my dir/out.mp4", emptyList(), null, headers)

        assertTrue(cmd.indexOf("-headers") < cmd.indexOf("-i "), cmd)
        assertEquals(
            listOf("-headers", "User-Agent: Mozilla/5.0 (X11; Linux)\r\nReferer: https://site/a \"b\"\r\n", "-i", "https://cdn/x.m3u8", "/tmp/my dir/out.mp4"),
            splitFfmpegArgs(cmd)
        )
    }

    @Test
    fun `buildFfmpegCommand rejects header injection`() {
        assertThrows(IllegalArgumentException::class.java) {
            buildFfmpegCommand("in", "out", emptyList(), null, mapOf("X" to "a\r\nEvil: 1"))
        }
    }

    @Test
    fun `getPosts and getPageInfo by url use UrlSkraper with the full url`() = runBlocking {
        val stub = RecordingUrlSkraper()
        val url = "https://mastodon.example/@user?max_id=42"

        withProviders(listOf(stub)) {
            Skrapers.getPosts(url).toList()
            val pageInfo = Skrapers.getPageInfo(url)
            assertEquals("n", pageInfo?.nick)
        }

        assertEquals(listOf("url:$url", "pageInfoUrl:$url"), stub.calls)
    }

    @Test
    fun `getPosts and getPageInfo by url fall back to path for plain skrapers`() = runBlocking {
        val stub = RecordingSkraper()

        withProviders(listOf(stub)) {
            Skrapers.getPosts("https://site.example/user?x=1").toList()
            assertNull(Skrapers.getPageInfo("https://site.example/user?x=1"))
        }

        assertEquals(listOf("path:/user", "pageInfoPath:/user"), stub.calls)
    }

    @Test
    fun `configure wraps client in RetryingSkraperClient and rebuilds providers`() {
        val config = SkraperClientConfig(readTimeout = Duration.ofSeconds(7))

        withRestoredSkrapers {
            Skrapers.configure(config)

            assertTrue(Skrapers.client is RetryingSkraperClient, Skrapers.client.toString())
            assertEquals(config, Skrapers.clientConfig)
            val facebook = Skrapers.providers.filterIsInstance<FacebookSkraper>().single()
            assertSame(Skrapers.client, facebook.client)
        }
    }

    @Test
    fun `configure fails fast and keeps state when the client cannot honour the config`() {
        // ktor is the auto-detected client on the test classpath and has no SOCKS support
        withRestoredSkrapers {
            val clientBefore = Skrapers.client
            val providersBefore = Skrapers.providers
            val configBefore = Skrapers.clientConfig

            assertThrows(UnsupportedOperationException::class.java) {
                Skrapers.configure(SkraperClientConfig(proxy = ProxyConfig(ProxyType.SOCKS, "h", 1080)))
            }

            assertSame(clientBefore, Skrapers.client)
            assertSame(providersBefore, Skrapers.providers)
            assertSame(configBefore, Skrapers.clientConfig)
        }
    }

    @Test
    fun `configure wraps an SPI client only when the config is the default`() {
        val spiClient = StubClient()

        val wrapped = Skrapers.buildConfiguredClient(SkraperClientConfig(), 2, spiClient)
        assertTrue(wrapped is RetryingSkraperClient)

        val error = assertThrows(IllegalStateException::class.java) {
            Skrapers.buildConfiguredClient(SkraperClientConfig(proxy = proxyHttp), 2, spiClient)
        }
        assertTrue(error.message!!.contains(StubClient::class.java.name), error.message)
    }

    @Test
    fun `Specific providers win over Mastodon`() {
        // the registration order (Mastodon second-to-last) is what makes specific hosts win; uses the default providers, nothing is mutated
        assertTrue(Skrapers.findSuitable("https://www.tiktok.com/@nasa") is TikTokSkraper)
        assertTrue(Skrapers.findSuitable("https://www.threads.com/@zuck") is ThreadsSkraper)
        assertTrue(Skrapers.findSuitable("https://mastodon.social/@Gargron") is MastodonSkraper)
    }

    private inline fun withProviders(providers: List<Skraper>, block: () -> Unit) {
        val before = Skrapers.providers
        try {
            Skrapers.providers = providers
            block()
        } finally {
            Skrapers.providers = before
        }
    }

    private class BytesClient(private val bytes: ByteArray) : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = HttpResponse(status = 200, body = bytes)
    }

    @Test
    fun `download refuses HTML saved as video`() {
        val html = "\uFEFF  <!DOCTYPE html><html><body>not a video</body></html>".toByteArray()
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        withRestoredSkrapers {
            try {
                Skrapers.client = BytesClient(html)
                Skrapers.providers = emptyList()
                val ex = assertThrows(IOException::class.java) {
                    runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/post/1.mp4"), dir, "out") }
                }
                assertTrue(ex.message!!.contains("returned an HTML page, not media"), ex.message)
                assertEquals(0, dir.listFiles()!!.size)
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun `download keeps binary media`() {
        val mp4 = byteArrayOf(0, 0, 0, 0x20) + "ftypmp42".toByteArray()
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        withRestoredSkrapers {
            try {
                Skrapers.client = BytesClient(mp4)
                Skrapers.providers = emptyList()
                val file = runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/v.mp4"), dir, "out") }
                assertTrue(file.exists())
                assertEquals(mp4.size.toLong(), file.length())
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun `download keeps image bytes`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        withRestoredSkrapers {
            try {
                Skrapers.client = BytesClient(png)
                Skrapers.providers = emptyList()
                val file = runBlocking { Skrapers.download(Image(url = "https://cdn.example.com/i.png"), dir, "out") }
                assertTrue(file.exists())
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    private fun downloadOffline(media: Media, filename: String? = null, bytes: ByteArray = byteArrayOf(0, 0, 0, 0x20) + "ftypmp42".toByteArray()): Pair<File, File> {
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        Skrapers.client = BytesClient(bytes)
        Skrapers.providers = emptyList()
        val file = runBlocking {
            if (filename == null) Skrapers.download(media, dir) else Skrapers.download(media, dir, filename)
        }
        return dir to file
    }

    @Test
    fun `download never writes outside destDir whatever the file name`() {
        listOf(
            "../../x" to ".._.._x.mp4",
            "..\\..\\x" to ".._.._x.mp4",
            "https://evil.example/a/b" to "https___evil.example_a_b.mp4",
            ".." to "media.mp4",
            "../Пост 42" to ".._Пост_42.mp4",
            "" to "media.mp4",
        ).forEach { (filename, expected) ->
            withRestoredSkrapers {
                val (dir, file) = downloadOffline(Video(url = "https://cdn.example.com/v.mp4"), filename)
                try {
                    assertEquals(dir.canonicalFile, file.canonicalFile.parentFile, filename)
                    assertEquals(expected, file.name, filename)
                    assertTrue(file.isFile, filename)
                } finally {
                    dir.deleteRecursively()
                }
            }
        }
    }

    @Test
    fun `download sanitizes the extension taken from the url`() {
        listOf(
            Video(url = "https://cdn.example.com/a.desktop/../x") to "out.mp4",
            Video(url = "https://cdn.example.com/v.mp4;evil=1") to "out.mp4",
            Video(url = "https://cdn.example.com/v.MP4") to "out.mp4",
            Image(url = "https://cdn.example.com/i.verylongextension") to "out.png",
            UnknownMedia(url = "https://cdn.example.com/blob") to "out.bin",
        ).forEach { (media, expected) ->
            withRestoredSkrapers {
                val (dir, file) = downloadOffline(media, "out")
                try {
                    assertEquals(dir.canonicalFile, file.canonicalFile.parentFile, media.url)
                    assertEquals(expected, file.name, media.url)
                } finally {
                    dir.deleteRecursively()
                }
            }
        }
    }

    @Test
    fun `download default file name from a hostile media url stays inside destDir`() {
        withRestoredSkrapers {
            val (dir, file) = downloadOffline(Video(url = "https://cdn.example.com/a/..%2F..%2Fevil.mp4"))
            try {
                assertEquals(dir.canonicalFile, file.canonicalFile.parentFile)
                assertEquals("..%2F..%2Fevil.mp4".replace("%", "_"), file.name)
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun `download refuses to follow a symlink out of destDir`() {
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        val outside = Files.createTempFile("skraper-outside", ".mp4").toFile()
        withRestoredSkrapers {
            try {
                Files.createSymbolicLink(File(dir, "out.mp4").toPath(), outside.toPath())
                Skrapers.client = BytesClient(byteArrayOf(1, 2, 3))
                Skrapers.providers = emptyList()
                assertThrows(IOException::class.java) {
                    runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/v.mp4"), dir, "out") }
                }
                assertEquals(0L, outside.length())
            } finally {
                dir.deleteRecursively()
                outside.delete()
            }
        }
    }

    private class StubFfmpeg(private val exitCode: Int) : FfmpegRunner {
        val commands = mutableListOf<String>()
        override suspend fun run(cmd: String): Int {
            commands += cmd
            File(splitFfmpegArgs(cmd).last()).writeText("partial")
            return exitCode
        }
    }

    @Test
    fun `hls download writes mp4 next to the requested name, even when the dir mentions m3u8`() {
        val dir = Files.createTempDirectory("m3u8-webm-").toFile()
        val ffmpeg = StubFfmpeg(0)
        withRestoredSkrapers {
            try {
                Skrapers.ffmpegRunner = ffmpeg
                Skrapers.providers = emptyList()
                val file = runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/m3u8/playlist.m3u8"), dir, "m3u8-video") }
                assertEquals(File(dir, "m3u8-video.mp4").canonicalFile, file.canonicalFile)
                assertTrue(file.isFile)
                assertEquals(File(dir, "m3u8-video.mp4").canonicalPath, splitFfmpegArgs(ffmpeg.commands.single()).last().let { File(it).canonicalPath })
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun `failed ffmpeg run throws and removes the partial file`() {
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        withRestoredSkrapers {
            try {
                Skrapers.ffmpegRunner = StubFfmpeg(1)
                Skrapers.providers = emptyList()
                val ex = assertThrows(IOException::class.java) {
                    runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/v.webm"), dir, "out") }
                }
                assertTrue(ex.message!!.contains("ffmpeg exited with 1 for https://cdn.example.com/v.webm"), ex.message)
                assertEquals(0, dir.listFiles()!!.size)
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun `hls download over a SOCKS proxy is refused instead of connecting directly`() {
        val dir = Files.createTempDirectory("skraper-dl").toFile()
        val ffmpeg = StubFfmpeg(0)
        withRestoredSkrapers {
            try {
                Skrapers.ffmpegRunner = ffmpeg
                Skrapers.providers = emptyList()
                Skrapers.clientConfig = SkraperClientConfig(proxy = ProxyConfig(ProxyType.SOCKS, "h", 1080))
                val ex = assertThrows(IOException::class.java) {
                    runBlocking { Skrapers.download(Video(url = "https://cdn.example.com/v.m3u8"), dir, "out") }
                }
                assertEquals("HLS/webm download over a SOCKS proxy is not supported", ex.message)
                assertTrue(ffmpeg.commands.isEmpty())
            } finally {
                dir.deleteRecursively()
            }
        }
    }

    private inline fun withRestoredSkrapers(block: () -> Unit) {
        val client = Skrapers.client
        val providers = Skrapers.providers
        val config = Skrapers.clientConfig
        val ffmpeg = Skrapers.ffmpegRunner
        try {
            block()
        } finally {
            Skrapers.client = client
            Skrapers.providers = providers
            Skrapers.clientConfig = config
            Skrapers.ffmpegRunner = ffmpeg
        }
    }
}
