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
package ru.sokomishalov.skraper.provider.youtube

import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.client.fetchString
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import ru.sokomishalov.skraper.model.Video
import ru.sokomishalov.skraper.provider.youtube.YoutubeSkraper.Companion.BASE_URL

/**
 * Resolves a direct muxed mp4 url through the anonymous InnerTube `player` endpoint using the ANDROID_VR client,
 * which (unlike the web client) returns plain stream urls without signature ciphers.
 */
internal class YoutubeVideoResolver(
    private val client: SkraperClient
) {

    suspend fun getVideo(video: Video): Video? {
        val videoId = YoutubeParser.parseVideoId(video.url) ?: return null

        val response = client.fetchString(
            HttpRequest(
                url = "$BASE_URL/youtubei/v1/player?prettyPrint=false",
                method = POST,
                headers = mapOf(
                    "Content-Type" to "application/json",
                    "User-Agent" to CLIENT_USER_AGENT
                ),
                body = playerRequestBody(videoId).toByteArray()
            )
        )

        return YoutubeParser.parsePlayerVideo(response.readJsonNodes())
    }

    private fun playerRequestBody(videoId: String): String {
        return """{"context":{"client":{"clientName":"$CLIENT_NAME","clientVersion":"$CLIENT_VERSION","androidSdkVersion":$ANDROID_SDK_VERSION,"hl":"en"}},"videoId":"$videoId","contentCheckOk":true,"racyCheckOk":true}"""
    }

    private companion object {
        private const val CLIENT_NAME = "ANDROID_VR"
        private const val CLIENT_VERSION = "1.60.19"
        private const val ANDROID_SDK_VERSION = 32
        private const val CLIENT_USER_AGENT = "com.google.android.apps.youtube.vr.oculus/$CLIENT_VERSION (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    }
}
