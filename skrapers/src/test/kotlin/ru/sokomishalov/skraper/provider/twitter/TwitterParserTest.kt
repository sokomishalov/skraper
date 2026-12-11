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
package ru.sokomishalov.skraper.provider.twitter

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.model.Image
import ru.sokomishalov.skraper.model.Video
import java.time.Duration
import java.time.Instant

class TwitterParserTest {

    private val nasa = Jsoup.parse(fixture("twitter/nasa.html"))
    private val spacex = Jsoup.parse(fixture("twitter/spacex.html"))

    @Test
    fun `parsePosts maps tweets from the Relay SSR payload`() {
        val posts = TwitterParser.parsePosts(nasa, "NASA")

        assertEquals(
            listOf("2130037478379663637", "2131076174310703349", "2130756463081492646", "2130729586384146929", "2130430880464470440"),
            posts.map { it.id }
        )

        val pinned = posts.first()
        assertEquals("https://x.com/NASA/status/2130037478379663637", pinned.url)
        assertEquals(
            "Seven images. Hundreds of thousands of light-years in view. Take it all in.\n\n" +
                "This is our first look at @NASARoman's view of the cosmos. Dive in further: https://www.nasa.gov/RomanFirstImages/",
            pinned.text
        )
        assertEquals(Instant.ofEpochMilli(1796675483000), pinned.publishedAt)
        assertEquals(99891, pinned.statistics.likes)
        assertEquals(21479, pinned.statistics.reposts)
        assertEquals(1990, pinned.statistics.comments)
        assertEquals(9013167, pinned.statistics.views)
        assertEquals(7, pinned.media.size)
        assertEquals(Image(url = "https://pbs.twimg.com/media/HY9oPZjW8AA6ZJJ.jpg", aspectRatio = 1080.0 / 1350), pinned.media.first())
        assertEquals("NASA", pinned.author?.nick)
        assertEquals("NASA", pinned.author?.name)
        assertEquals("https://x.com/NASA", pinned.author?.url)
        assertTrue(pinned.author?.avatar?.url.orEmpty().startsWith("https://pbs.twimg.com/profile_images/"))
    }

    @Test
    fun `parsePosts trims media links by code points after emoji`() {
        val post = TwitterParser.parsePosts(nasa, "NASA").first { it.id == "2131076174310703349" }

        assertTrue(post.text.orEmpty().startsWith("Get ready for a show! 🌠"))
        assertTrue(post.text.orEmpty().endsWith("Learn more: https://go.nasa.gov/4l4V8Kj"))
    }

    @Test
    fun `parsePosts maps videos to the best mp4 variant with cover thumbnail`() {
        val posts = TwitterParser.parsePosts(spacex, "SpaceX")
        val post = posts.first { it.id == "2131390713023897991" }

        assertEquals("Falcon 9’s first stage lands on LZ-4", post.text)
        val video = post.media.single() as Video
        assertTrue(video.url.startsWith("https://video.twimg.com/amplify_video/2131390654920204288/vid/avc1/3840x2160/"))
        assertEquals("https://pbs.twimg.com/amplify_video_thumb/2131390654920204288/img/WUCUZKxEtPIk5UdT.jpg", video.thumbnail?.url)
        assertEquals(3840.0 / 2160, video.aspectRatio)
        assertEquals(Duration.ofMillis(20030), video.duration)

        val textOnly = posts.first { it.id == "2121316300702056595" }
        assertEquals("Watch Starship Flight 15\nhttps://x.com/i/broadcasts/2brajgZlOKRMka", textOnly.text)
        assertTrue(textOnly.media.isEmpty())
    }

    @Test
    fun `parsePosts dedupes repeated tweet entities`() {
        val doubled = Jsoup.parse(fixture("twitter/nasa.html") + fixture("twitter/nasa.html"))

        val posts = TwitterParser.parsePosts(doubled, "NASA")

        assertEquals(5, posts.size)
        assertEquals(posts.map { it.id }.distinct(), posts.map { it.id })
    }

    @Test
    fun `parsePosts returns empty list without payload`() {
        assertTrue(TwitterParser.parsePosts(Jsoup.parse("<html><body>Something went wrong</body></html>"), "NASA").isEmpty())
    }

    @Test
    fun `parsePageInfo reads the UserByScreenName payload`() {
        val info = TwitterParser.parsePageInfo(nasa, "NASA")!!

        assertEquals("NASA", info.nick)
        assertEquals("NASA", info.name)
        assertEquals("Making the seemingly impossible, possible. ✨", info.description)
        assertEquals(74645, info.statistics?.posts)
        assertEquals(92016825, info.statistics?.followers)
        assertEquals(115, info.statistics?.following)
        assertEquals("https://pbs.twimg.com/profile_images/1321163587679784960/0ZxKlEKB_400x400.jpg", info.avatar?.url)
        assertEquals("https://pbs.twimg.com/profile_banners/11348282/1796679836", info.cover?.url)
        assertEquals("https://x.com/NASA", info.url)
    }

    @Test
    fun `parsePageInfo falls back to og tags`() {
        val html = Jsoup.parse(fixture("twitter/nasa.html")).apply { select("script").remove() }

        val info = TwitterParser.parsePageInfo(html, "NASA")!!

        assertEquals("NASA", info.nick)
        assertEquals("NASA", info.name)
        assertEquals("Making the seemingly impossible, possible. ✨", info.description)
        assertEquals("https://x.com/NASA", info.url)
    }

    @Test
    fun `parsePageInfo treats explicit JSON nulls as absent`() {
        val payload = """{\"data\":{\"user_result_by_screen_name\":{\"result\":{\"core\":{\"screen_name\":\"NASA\",\"name\":null},\"profile_bio\":{\"description\":null}}}}}"""
        val html = Jsoup.parse(
            "<html><head><meta property=\"og:description\" content=\"From og\"/></head>" +
                "<body><script>x({value:\"$payload\"})</script></body></html>"
        )

        val info = TwitterParser.parsePageInfo(html, "NASA")!!

        assertEquals("NASA", info.nick)
        assertEquals("NASA", info.name)
        assertEquals("From og", info.description)
    }
}
