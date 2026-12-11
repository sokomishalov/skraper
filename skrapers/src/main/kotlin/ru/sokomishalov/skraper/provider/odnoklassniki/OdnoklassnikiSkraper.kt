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
package ru.sokomishalov.skraper.provider.odnoklassniki

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.jsoup.nodes.Document
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchDocument
import ru.sokomishalov.skraper.client.fetchOpenGraphMedia
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostMatches
import ru.sokomishalov.skraper.model.*
import java.net.URL

open class OdnoklassnikiSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    override fun getPosts(path: String): Flow<Post> = flow {
        emitBatch(OdnoklassnikiParser.parsePosts(getPage(path = path))) { this }
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return OdnoklassnikiParser.parsePageInfo(getPage(path = path))
    }

    override fun supports(url: String): Boolean {
        return url.urlHostMatches(*HOSTS)
    }

    override suspend fun resolve(media: Media): Media {
        // direct cdn links (mycdn.me ...) are already resolved: only ok.ru pages are opened
        if (!media.url.urlHostMatches(*HOSTS)) return media
        if (media is Video) {
            val page = try {
                getPage(path = URL(media.url).file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            OdnoklassnikiParser.parseVideo(page, media)?.let { return it }
        }
        return client.fetchOpenGraphMedia(media)
    }

    private suspend fun getPage(path: String): Document? {
        return client.fetchDocument(
            request = HttpRequest(url = BASE_URL.buildFullURL(path = path)),
        )
    }

    companion object {
        const val BASE_URL: String = "https://ok.ru"
        private val HOSTS = arrayOf("ok.ru", "odnoklassniki.ru")
    }
}