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

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image

/**
 * `milota.html` is `https://ok.ru/milota` captured with `/usr/bin/curl`, trimmed to the head and the first five feed items.
 *
 * Image urls keep the existing `"https:" + src` mapping, which doubles the scheme because ok.ru now serves absolute
 * urls (a live defect left for Task 13A; behaviour is preserved here).
 */
class OdnoklassnikiParserTest {

    private val page = Jsoup.parse(fixture("odnoklassniki/milota.html"))

    @Test
    fun `parsePosts maps feed items`() {
        val posts = OdnoklassnikiParser.parsePosts(page)

        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("030200002f81bbd3008900007caf76e66689", first.id)
        assertNull(first.text)
        assertTrue(OdnoklassnikiParser.parsePosts(page)[2].text.orEmpty().startsWith("У каждой женщины есть украшение, которое"))
        assertEquals(1, first.media.size)
        assertTrue(first.media.single() is Image)
        assertTrue(first.media.single().url.contains("https://vki999.okcdn.ru/i?r="))
        assertEquals("https://ok.ru/milota/topic/158760778884489", first.url)
        assertEquals("milota", first.author?.nick)
        assertEquals("Мурлыка! Кошки, коты и котята.", first.author?.name)
        assertEquals("https://ok.ru/milota", first.author?.url)
    }

    @Test
    fun `parsePosts maps like, comment and reshare counters`() {
        val posts = OdnoklassnikiParser.parsePosts(page)

        assertEquals(listOf<Int?>(0, 10, 1, 29, null), posts.map { it.statistics.likes })
        assertEquals(listOf<Int?>(0, 0, 0, 0, null), posts.map { it.statistics.reposts })
        assertEquals(listOf<Int?>(null, null, null, null, null), posts.map { it.statistics.comments })
    }

    @Test
    fun `parsePageInfo reads og tags`() {
        val info = OdnoklassnikiParser.parsePageInfo(page)!!

        assertEquals("52234248454281", info.nick)
        assertEquals("Мурлыка! Кошки, коты и котята.", info.name)
        assertTrue(info.description.orEmpty().contains("Добрая группа"))
        assertTrue(info.avatar!!.url.startsWith("https://vki999.okcdn.ru/i?r="))
        assertNull(OdnoklassnikiParser.parsePageInfo(null))
    }
}
