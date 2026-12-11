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
package ru.sokomishalov.skraper.provider.tumblr

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import ru.sokomishalov.skraper.internal.jsoup.*
import ru.sokomishalov.skraper.internal.number.div
import ru.sokomishalov.skraper.internal.parse.openGraph
import ru.sokomishalov.skraper.model.*

/**
 * Pure mapping of tumblr blog pages (`<article>` feed) to skraper models.
 */
internal object TumblrParser {

    private const val WEB_URL = "https://www.tumblr.com"

    fun parsePosts(document: Document?): List<Post> {
        return document?.getElementsByTag("article").orEmpty().map { it.toPost() }
    }

    fun parsePageInfo(document: Document?): PageInfo {
        val og = document?.openGraph().orEmpty()
        val username = document?.selectFirst("meta[property=profile:username]")?.attr("content")

        return PageInfo(
            nick = username.orEmpty(),
            name = og["title"].orEmpty(),
            description = og["description"].orEmpty(),
            avatar = Image(
                url = og["image"].orEmpty(),
                aspectRatio = og["image:width"]?.toDoubleOrNull() / og["image:height"]?.toDoubleOrNull()
            ),
            cover = document
                ?.getFirstElementByAttributeValue("data-login-wall-type", "blogView")
                ?.getFirstElementByTag("img")
                ?.attr("src")
                ?.toImage()
        )
    }

    private fun Element.toPost(): Post {
        val id = getFirstElementByAttribute("data-login-wall-id")
            ?.attr("data-login-wall-id")
            .orEmpty()
        // `/<blog>/<post id>`
        val permalink = selectFirst("a[rel=bookmark]")?.attr("href")?.takeIf { it.startsWith("/") }
        val blog = permalink?.removePrefix("/")?.substringBefore("/")?.takeIf { it.isNotEmpty() }

        return Post(
            id = id,
            text = getFirstElementByAttributeValue("data-login-wall-type", "tags")
                ?.parent()
                ?.wholeText()
                .orEmpty(),
            media = getElementsByTag("figure").filter { it.closest("header") == null }.mapNotNull { f ->
                val video = f.getFirstElementByTag("video")
                val img = f.getFirstElementByTag("img")

                when {
                    video != null -> video.getFirstElementByTag("source")?.attr("src")?.toVideo()
                    img != null -> img.attr("srcset").split(", ").lastOrNull()?.substringBefore(" ")?.toImage()
                    else -> null
                }
            },
            url = permalink?.let { WEB_URL + it },
            author = blog?.let { Author(nick = it, url = "$WEB_URL/$it") }
        )
    }
}
