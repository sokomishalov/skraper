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
package ru.sokomishalov.skraper.provider.rutube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostOrNull
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import ru.sokomishalov.skraper.model.Video

/**
 * Rutube via the anonymous public JSON API. Path: `/channel/<id>/` (or `/video/person/<id>/`).
 * Video media keeps the watch-page url; [resolve] swaps it for the signed (expiring) HLS playlist (m3u8).
 *
 * @author sokomishalov
 */
open class RutubeSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        val channelId = parseChannelId(path) ?: return@flow
        val seen = mutableSetOf<String>()
        var url: String? = "$API_URL/video/person/$channelId/?format=json&page=1"
        while (url != null && seen.add(url)) {
            val json = client.fetchString(HttpRequest(url = url)) ?: break
            emitBatch(RutubeParser.parsePosts(json)) { this }
            url = RutubeParser.parseNextPage(json)
        }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        val channelId = parseChannelId(path) ?: return null
        return client.fetchString(HttpRequest(url = "$API_URL/profile/user/$channelId/?format=json"))?.let { RutubeParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        return url.urlHostOrNull() in HOSTS
    }

    override suspend fun resolve(media: Media): Media {
        if (media !is Video) return media
        return try {
            val id = RutubeParser.parseVideoId(media.url) ?: return media
            val options = client.fetchString(HttpRequest(url = "$API_URL/play/options/$id/?no_404=true&referer=https%3A%2F%2Frutube.ru&pver=v2")) ?: return media
            RutubeParser.parseStreamUrl(options)?.let { media.copy(url = it) } ?: media
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            media
        }
    }

    private fun parseChannelId(path: String): String? {
        val segments = path.trim('/').split('/').filter { it.isNotBlank() }
        return when {
            segments.size >= 2 && segments[0] == "channel" -> segments[1]
            segments.size >= 3 && segments[0] == "video" && segments[1] == "person" -> segments[2]
            segments.size == 1 && segments[0].all { it.isDigit() } -> segments[0]
            else -> null
        }
    }

    companion object {
        private const val API_URL: String = "https://rutube.ru/api"
        private val HOSTS = setOf("rutube.ru", "www.rutube.ru")
    }
}
