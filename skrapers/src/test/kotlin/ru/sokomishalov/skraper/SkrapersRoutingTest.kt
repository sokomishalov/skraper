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

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.provider.bluesky.BlueskySkraper
import ru.sokomishalov.skraper.provider.coub.CoubSkraper
import ru.sokomishalov.skraper.provider.dzen.DzenSkraper
import ru.sokomishalov.skraper.provider.facebook.FacebookSkraper
import ru.sokomishalov.skraper.provider.flickr.FlickrSkraper
import ru.sokomishalov.skraper.provider.habr.HabrSkraper
import ru.sokomishalov.skraper.provider.hackernews.HackerNewsSkraper
import ru.sokomishalov.skraper.provider.ifunny.IFunnySkraper
import ru.sokomishalov.skraper.provider.instagram.InstagramSkraper
import ru.sokomishalov.skraper.provider.linkedin.LinkedinSkraper
import ru.sokomishalov.skraper.provider.mastodon.MastodonSkraper
import ru.sokomishalov.skraper.provider.ninegag.NinegagSkraper
import ru.sokomishalov.skraper.provider.odnoklassniki.OdnoklassnikiSkraper
import ru.sokomishalov.skraper.provider.pikabu.PikabuSkraper
import ru.sokomishalov.skraper.provider.pinterest.PinterestSkraper
import ru.sokomishalov.skraper.provider.reddit.RedditSkraper
import ru.sokomishalov.skraper.provider.rss.RssSkraper
import ru.sokomishalov.skraper.provider.rutube.RutubeSkraper
import ru.sokomishalov.skraper.provider.soundcloud.SoundCloudSkraper
import ru.sokomishalov.skraper.provider.substack.SubstackSkraper
import ru.sokomishalov.skraper.provider.telegram.TelegramSkraper
import ru.sokomishalov.skraper.provider.threads.ThreadsSkraper
import ru.sokomishalov.skraper.provider.tiktok.TikTokSkraper
import ru.sokomishalov.skraper.provider.tumblr.TumblrSkraper
import ru.sokomishalov.skraper.provider.twitch.TwitchSkraper
import ru.sokomishalov.skraper.provider.twitter.TwitterSkraper
import ru.sokomishalov.skraper.provider.vimeo.VimeoSkraper
import ru.sokomishalov.skraper.provider.vk.VkSkraper
import ru.sokomishalov.skraper.provider.weibo.WeiboSkraper
import ru.sokomishalov.skraper.provider.youtube.YoutubeSkraper

/**
 * Offline url routing: every provider claims its own hosts (subdomains and the TLDs it served before included)
 * and rejects lookalike hosts; [Skrapers.findSuitable] picks the right provider. Reads the default providers only.
 */
class SkrapersRoutingTest {

    private object NoNetworkClient : SkraperClient {
        override suspend fun request(request: HttpRequest): HttpResponse = error("no network in routing tests: ${request.url}")
    }

    private class Case(val skraper: Skraper, val legit: List<String>, val lookalike: List<String>)

    private val cases = listOf(
        Case(FacebookSkraper(NoNetworkClient), listOf("https://m.facebook.com/nasa", "https://fb.watch/abc/"), listOf("https://notfacebook.com/nasa", "https://facebook.com.evil.io/nasa")),
        Case(InstagramSkraper(NoNetworkClient), listOf("https://www.instagram.com/nasa/"), listOf("https://instagram.com.evil.io/nasa", "https://myinstagram.com/nasa")),
        Case(TwitterSkraper(NoNetworkClient), listOf("https://mobile.twitter.com/elonmusk", "https://x.com/elonmusk"), listOf("https://nottwitter.com/elonmusk")),
        Case(YoutubeSkraper(NoNetworkClient), listOf("https://m.youtube.com/@MrBeast", "https://youtu.be/dQw4w9WgXcQ"), listOf("https://youtube.com.evil.io/watch?v=1", "https://notyoutube.com/@x")),
        Case(TikTokSkraper(NoNetworkClient), listOf("https://vm.tiktok.com/ZM123/", "https://www.tiktok.com/@nasa"), listOf("https://mytiktok.com/@nasa")),
        Case(TelegramSkraper(NoNetworkClient), listOf("https://t.me/durov", "https://telegram.me/durov"), listOf("https://about.meta.com/feed", "https://somet.me/durov")),
        Case(TwitchSkraper(NoNetworkClient), listOf("https://www.twitch.tv/videos/1"), listOf("https://twitch.tv.evil.io/videos/1", "https://nottwitch.tv/x")),
        Case(RedditSkraper(NoNetworkClient), listOf("https://old.reddit.com/r/memes", "https://www.reddit.com/r/memes"), listOf("https://notreddit.com/r/memes")),
        Case(NinegagSkraper(NoNetworkClient), listOf("https://9gag.com/u/x"), listOf("https://my9gag.com/u/x")),
        Case(
            PinterestSkraper(NoNetworkClient),
            listOf("https://www.pinterest.com/nasa/", "https://ru.pinterest.com/nasa/", "https://www.pinterest.ru/pin/1/", "https://www.pinterest.co.uk/nasa/", "https://pinterest.com.au/nasa/", "https://www.pinterest.de/nasa/"),
            listOf("https://pinterest.evil.io/nasa", "https://mypinterest.com/nasa", "https://pinterest-clone.com/nasa", "https://pinterest.com.evil.io/nasa", "https://pinterest.co.xx/nasa", "https://pinterest.top/nasa", "https://www.pinterest.co.zz/nasa", "https://pinterest.com.xx/nasa")
        ),
        Case(FlickrSkraper(NoNetworkClient), listOf("https://www.flickr.com/photos/nasahqphoto/"), listOf("https://flickr.com.evil.io/photos/x")),
        Case(TumblrSkraper(NoNetworkClient), listOf("https://thedankest.tumblr.com/post/1"), listOf("https://nottumblr.com/x")),
        Case(IFunnySkraper(NoNetworkClient), listOf("https://ifunny.co/user/x", "https://br.ifunny.co/user/x"), listOf("https://ifunny.co.evil.io/user/x")),
        Case(VkSkraper(NoNetworkClient), listOf("https://vk.com/mdk", "https://m.vk.com/mdk", "https://vk.ru/mdk"), listOf("https://ivk.com/mdk", "https://vk.ru.evil.io/mdk")),
        Case(PikabuSkraper(NoNetworkClient), listOf("https://pikabu.ru/@x"), listOf("https://pikabu.ru.evil.io/@x")),
        Case(VimeoSkraper(NoNetworkClient), listOf("https://player.vimeo.com/video/1", "https://vimeo.com/1"), listOf("https://notvimeo.com/1")),
        Case(OdnoklassnikiSkraper(NoNetworkClient), listOf("https://ok.ru/group/1", "https://m.ok.ru/group/1", "https://odnoklassniki.ru/group/1"), listOf("https://ebook.ru/rss", "https://book.ru/x")),
        Case(CoubSkraper(NoNetworkClient), listOf("https://coub.com/view/1"), listOf("https://coub.com.evil.io/view/1")),
        Case(BlueskySkraper(NoNetworkClient), listOf("https://bsky.app/profile/x", "https://BSKY.app/profile/x"), listOf("https://bsky.app.evil.io/profile/x")),
        Case(HackerNewsSkraper(NoNetworkClient), listOf("https://news.ycombinator.com/user?id=pg", "https://NEWS.ycombinator.com/news"), listOf("https://news.ycombinator.com.evil.io/news", "https://news.ycombinator.com/rss")),
        Case(SubstackSkraper(NoNetworkClient), listOf("https://astralcodexten.substack.com/", "https://substack.com/@x", "https://WWW.Substack.com/@x"), listOf("https://substack.com.evil.io/@x")),
        Case(HabrSkraper(NoNetworkClient), listOf("https://habr.com/ru/hubs/kotlin/articles/", "https://HABR.com/ru/hubs/kotlin/articles/"), listOf("https://habr.com.evil.io/ru/hubs/kotlin/", "https://habr.com/ru/rss/hubs/kotlin/")),
        Case(DzenSkraper(NoNetworkClient), listOf("https://dzen.ru/rbc.ru", "https://DZEN.ru/rbc.ru", "https://zen.yandex.ru/rbc.ru"), listOf("https://evildzen.ru/rbc.ru")),
        Case(RutubeSkraper(NoNetworkClient), listOf("https://rutube.ru/channel/1/", "https://RUTUBE.ru/channel/1/"), listOf("https://rutube.ru.evil.io/channel/1/")),
        Case(LinkedinSkraper(NoNetworkClient), listOf("https://www.LinkedIn.com/company/x/"), listOf("https://notlinkedin.com/company/x/")),
        Case(SoundCloudSkraper(NoNetworkClient), listOf("https://soundcloud.com/x", "https://m.SoundCloud.com/x"), listOf("https://soundcloud.com.evil.io/x")),
        Case(WeiboSkraper(NoNetworkClient), listOf("https://m.weibo.cn/u/1", "https://Weibo.com/u/1"), listOf("https://notweibo.com/u/1")),
        Case(ThreadsSkraper(NoNetworkClient), listOf("https://www.threads.net/@zuck", "https://threads.com/@zuck"), listOf("https://threads.net.evil.io/@zuck")),
        Case(
            MastodonSkraper(NoNetworkClient),
            listOf("https://mastodon.social/@Gargron", "https://mastodon.social/users/Gargron", "https://mastodon.social/tags/kotlin", "https://mastodon.social/tags/rss", "https://mastodon.social/tags/feed/", "https://mastodon.social/users/rss", "https://mastodon.social/users/feed"),
            listOf("https://mastodon.social/@Gargron.rss", "https://mastodon.social/tags/kotlin.rss", "https://mastodon.social/tags/kotlin/index.xml", "https://mastodon.social/users/Gargron/feed", "https://mastodon.social/users/Gargron/statuses/1")
        ),
    )

    @TestFactory
    fun `providers claim their hosts and reject lookalikes`(): List<DynamicTest> = cases.map { case ->
        dynamicTest(case.skraper.javaClass.simpleName) {
            case.legit.forEach { assertTrue(case.skraper.supports(it), "${case.skraper.javaClass.simpleName} must support $it") }
            case.lookalike.forEach { assertFalse(case.skraper.supports(it), "${case.skraper.javaClass.simpleName} must not support $it") }
        }
    }

    @Test
    fun `malformed urls are supported by nobody`() {
        cases.forEach { assertFalse(it.skraper.supports("not a url"), it.skraper.javaClass.simpleName) }
    }

    @Test
    fun `lookalike hosts route to the right provider`() {
        assertRoutedTo<RssSkraper>("https://about.meta.com/feed")
        assertRoutedTo<RssSkraper>("https://ebook.ru/rss")
        assertRoutedTo<RssSkraper>("https://mastodon.social/@Gargron.rss")
        assertRoutedTo<RssSkraper>("https://mastodon.social/tags/kotlin.rss")
        assertRoutedTo<RssSkraper>("https://mastodon.social/tags/kotlin/index.xml")
        assertRoutedTo<RssSkraper>("https://news.ycombinator.com/rss")
        assertRoutedTo<MastodonSkraper>("https://mastodon.social/@Gargron")
        assertRoutedTo<MastodonSkraper>("https://mastodon.social/tags/rss")
        assertRoutedTo<MastodonSkraper>("https://mastodon.social/tags/feed")
        assertRoutedTo<TelegramSkraper>("https://t.me/durov")
        assertRoutedTo<OdnoklassnikiSkraper>("https://ok.ru/group/1")
        assertRoutedTo<PinterestSkraper>("https://www.pinterest.co.uk/nasa/")
        assertRoutedTo<PinterestSkraper>("https://www.pinterest.co.kr/nasa/")
        assertRoutedTo<PinterestSkraper>("https://uk.pinterest.com/nasa/")
    }

    private inline fun <reified T : Skraper> assertRoutedTo(url: String) {
        val found = Skrapers.findSuitable(url)
        assertTrue(found is T, "$url must be routed to ${T::class.java.simpleName}, got ${found?.javaClass?.simpleName}")
    }
}
