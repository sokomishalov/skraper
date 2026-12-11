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
@file:Suppress("ArrayInDataClass")

package ru.sokomishalov.skraper.client

/**
 * @property cookies name to value of every `Set-Cookie` header of the response, attributes dropped
 */
data class HttpResponse @JvmOverloads constructor(
    val status: Int = 200,
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
    val cookies: Map<String, String> = emptyMap()
)
