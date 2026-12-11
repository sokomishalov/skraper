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

/**
 * Loads a test fixture from `src/test/resources/fixtures/<path>` as UTF-8 text.
 */
fun fixture(path: String): String {
    val resource = "/fixtures/${path.trimStart('/')}"
    val stream = object {}.javaClass.getResourceAsStream(resource)
        ?: error("Fixture not found on test classpath: $resource")
    return stream.use { it.readBytes().toString(Charsets.UTF_8) }
}
