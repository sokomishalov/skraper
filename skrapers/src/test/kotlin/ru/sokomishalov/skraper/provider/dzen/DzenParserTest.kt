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
package ru.sokomishalov.skraper.provider.dzen

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import java.time.Instant

class DzenParserTest {

    @Test
    fun `parsePosts keeps only cards`() {
        val posts = DzenParser.parsePosts(fixture("dzen/rbc-export.json"))

        // 6 items: one of them is a shorts floor, not a card
        assertEquals(5, posts.size)
        val first = posts.first()
        assertEquals("565366179896325635", first.id)
        assertTrue(first.text.orEmpty().startsWith("Минобороны сообщило о поражении металлургического комбината «Запорожье»\nРоссийские военные"))
        assertEquals(Instant.ofEpochSecond(1797005651), first.publishedAt)
        assertEquals("https://dzen.ru/a/axwhknv_WwiNBkx1", first.url)
        assertEquals("РБК", first.author?.name)
        assertEquals(0, first.statistics.comments)
        assertNull(first.statistics.views)
        assertTrue(first.media.isEmpty())
    }

    @Test
    fun `parsePosts maps cover image and views`() {
        val posts = DzenParser.parsePosts(fixture("dzen/rbc-export.json"))
        val withViews = posts.single { it.statistics.views != null }

        assertEquals(3, withViews.statistics.views)
        assertTrue(withViews.media.single() is Image)
        assertTrue(withViews.media.single().url.startsWith("https://avatars.dzeninfra.ru/get-zen_doc/"))
    }

    @Test
    fun `parseNextLink reads more link`() {
        assertTrue(DzenParser.parseNextLink(fixture("dzen/rbc-export.json")).orEmpty().contains("channel-more?channel_name=rbc.ru"))
        assertNull(DzenParser.parseNextLink("""{"items":[]}"""))
    }

    @Test
    fun `parseChannelInfo reads channel source`() {
        val info = DzenParser.parseChannelInfo(fixture("dzen/rbc-export.json"))!!

        assertEquals("rbc.ru", info.nick)
        assertEquals("РБК", info.name)
        assertTrue(info.description.orEmpty().startsWith("Главные новости"))
        assertEquals(944291, info.statistics?.followers)
        assertEquals("https://dzen.ru/rbc.ru", info.url)
        assertTrue(info.avatar?.url.orEmpty().startsWith("https://avatars.dzeninfra.ru/get-zen-logos/"))
        assertTrue(info.cover?.url.orEmpty().endsWith("/orig"))
    }

    @Test
    fun `parseChannelInfo is null without channel`() {
        assertNull(DzenParser.parseChannelInfo("""{"items":[]}"""))
    }

    @Test
    fun `export url handles slug, id and urls`() {
        assertEquals("https://dzen.ru/api/v3/launcher/export?channel_name=rbc.ru", DzenParser.exportUrl("/rbc.ru"))
        assertEquals("https://dzen.ru/api/v3/launcher/export?channel_name=rbc.ru", DzenParser.exportUrl("https://dzen.ru/rbc.ru?x=1"))
        assertEquals("https://dzen.ru/api/v3/launcher/export?channel_id=5314178288318106242", DzenParser.exportUrl("/id/5314178288318106242"))
        assertEquals("https://dzen.ru/api/v3/launcher/export?channel_id=abc", DzenParser.exportUrl("https://dzen.ru/id/abc"))
    }
}
