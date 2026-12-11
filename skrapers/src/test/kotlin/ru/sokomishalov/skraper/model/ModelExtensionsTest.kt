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
package ru.sokomishalov.skraper.model

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class ModelExtensionsTest {

    @Test
    fun buildFullURL() {
        val baseURL = "https://www.youtube.com/"
        val res = baseURL.buildFullURL(path = "user/VineAholic", queryParams = mapOf("gl" to "En", "hl" to "en"))

        assertEquals("https://www.youtube.com/user/VineAholic?gl=En&hl=en", res)
    }

    @Test
    fun `Post and PageInfo keep positional construction`() {
        val post = Post("1", "t")
        assertEquals(null, post.url)
        assertEquals(null, post.author)
        assertEquals(null, PageInfo(nick = "n").url)
        assertEquals("x", Author(nick = "x").name)
    }

    @Test
    fun `original five-arg Post keeps compiling and new fields round-trip`() {
        val old = Post("1", "t", null, PostStatistics(), emptyList())
        assertEquals(null, old.url)
        assertEquals(null, old.author)

        val avatar = Image("https://a/img.png")
        val author = Author(nick = "n", name = "N", url = "https://a/n", avatar = avatar)
        val post = Post("1", "t", url = "https://a/p/1", author = author)
        assertEquals("https://a/p/1", post.url)
        assertEquals(author, post.author)
        assertEquals("https://a/n", post.author?.url)
        assertEquals(avatar, post.author?.avatar)
        assertEquals("https://a/page", PageInfo(nick = "n", url = "https://a/page").url)
    }
}
