Skraper
========
~~Here should be some fancy logo~~

[![Awesome Kotlin Badge](https://kotlin.link/awesome-kotlin.svg)](https://github.com/KotlinBy/awesome-kotlin)
[![Apache License 2](https://img.shields.io/badge/license-ASF2-blue.svg)](https://choosealicense.com/licenses/apache-2.0/)
[![](https://img.shields.io/maven-central/v/ru.sokomishalov.skraper/skrapers)](https://mvnrepository.com/artifact/ru.sokomishalov.skraper/skrapers)
[![](https://img.shields.io/jitpack/v/github/sokomishalov/skraper)](https://jitpack.io/#sokomishalov/skraper)

# Overview

Kotlin/Java library and cli tool which allows scraping and downloading posts, attachments, other meta from 30
sources without any authorization or full page rendering. Based on jsoup, jackson and kotlin-coroutines.

Repository contains:

- [Cli tool](#cli-tool)
- [Kotlin library](#kotlin-library)
- [MCP server](#mcp-server)
- [Telegram bot](#telegram-bot)

Current list of implemented sources:

- [Facebook](https://facebook.com) (partial: page info and the latest post)
- [Instagram](https://instagram.com) (partial: profile info only, posts need authorization)
- [Twitter / X](https://twitter.com) (partial: the latest ~5 tweets plus the pinned one)
- [Youtube](https://youtube.com)
- [TikTok](https://tiktok.com) (partial: the latest ~11 videos from the creator embed)
- [Telegram](https://t.me)
- [Twitch](https://twitch.tv)
- [Reddit](https://reddit.com) (blocked by IP from some regions, use a [proxy](#a-note-on-proxies))
- [9GAG](https://9gag.com)
- [Pinterest](https://pinterest.com) (posts come from RSS)
- [Flickr](https://flickr.com)
- [Tumblr](https://tumblr.com)
- [Vimeo](https://vimeo.com) (lists come from RSS, media from the player config; DRM-protected videos can not be resolved)
- [IFunny](https://ifunny.co)
- [Coub](https://coub.com)
- [VK](https://vk.com) (community walls; personal walls need authorization)
- [Odnoklassniki](https://ok.ru)
- [Pikabu](https://pikabu.ru) (partial: DDoS-Guard blocks non-browser clients)
- [Bluesky](https://bsky.app)
- [Hacker News](https://news.ycombinator.com)
- [Habr](https://habr.com) (hub and user article lists)
- [Substack](https://substack.com) (`*.substack.com`; custom-domain publications via `SubstackSkraper` directly)
- [Rutube](https://rutube.ru) (channels; video resolves to an HLS m3u8 playlist)
- [Dzen](https://dzen.ru) (channels; video is not resolved)
- [LinkedIn](https://www.linkedin.com) (public company and profile pages, no pagination; auth wall yields no data)
- [SoundCloud](https://soundcloud.com) (user tracks; `client_id` is discovered at runtime; audio resolves to a progressive mp3 or HLS stream, `SNIP` tracks are 30 s previews)
- [Weibo](https://weibo.com) (user timelines via m.weibo.cn; anonymous visitor cookies are obtained at runtime; anonymous access yields only the first page, ~10 posts)
- [Threads](https://www.threads.com) (user threads, anonymous; the LSD token, GraphQL doc id and relay-provider flags are discovered from the web app at runtime)
- [Mastodon](https://joinmastodon.org) (any instance)
- RSS / Atom feeds (any site)

# A note on proxies

Most social networks and content platforms are quite aggressive towards scraping: they rate-limit, captcha-wall and
ban IP addresses which produce suspicious traffic. A high-quality proxy (especially a mobile one — platforms are very
reluctant to ban mobile carrier IP ranges since thousands of real users share the same address) is essential for any
serious scraping workload, otherwise sooner or later your requests will start failing.

I highly recommend these providers, they work great in tandem with skraper:

- [mobileproxy.space](https://mobileproxy.space/?p=269737) — reliable mobile proxies with rotating IPs, wide geo
  coverage and a convenient API
- [proxys.io](https://proxys.io/?refid=461044) — affordable private IPv4/IPv6 and mobile proxies in many countries

Configure a proxy once for all providers and clients (the client is rebuilt with retries, 3 by default):

```kotlin
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.ProxyConfig
import ru.sokomishalov.skraper.client.SkraperClientConfig

Skrapers.configure(
    config = SkraperClientConfig(proxy = ProxyConfig.parse("http://user:pass@host:port")),
    retries = 3
)
```

Or from the cli: `./skraper --proxy http://user:pass@host:port reddit /r/memes`.

Proxy support by client:

- `JdkSkraperClient` (the JDK fallback; `DefaultBlockingSkraperClient` is its no-proxy default instance): HTTP with
  authorization (Basic over HTTPS tunnelling requires `-Djdk.http.auth.tunneling.disabledSchemes=`), SOCKS without
  credentials (an authenticated SOCKS proxy is refused with `UnsupportedOperationException`)
- `OkHttpSkraperClient`: HTTP(S) with authorization, SOCKS without credentials (an authenticated SOCKS proxy is refused)
- `SpringReactiveSkraperClient`: HTTP(S) with authorization, no SOCKS; requires `spring-context` on the classpath (Spring 6.1+)
- `KtorSkraperClient`: unauthenticated HTTP proxies only, use OkHttp for anything else

An `https://` proxy url is an alias of `http://`: the proxy itself is an HTTP CONNECT proxy reached in plain text
(https targets are still tunnelled end-to-end, but the proxy credentials are not encrypted on the way to the proxy).

ffmpeg downloads (HLS/webm) use HTTP proxies too (the built-in runner passes the proxy in the `http_proxy` environment
variable, so credentials don't show up in the process list). With a SOCKS proxy they fail with an `IOException`
instead of connecting directly, because ffmpeg can't use SOCKS for them.

# Bugs

Unfortunately, each web-site is subject to change without any notice, so the tool may work incorrectly because of that.
If that happens, please let me know via an issue.

# Cli tool

Cli tool allows to:

- download media with flag `--media-only` from almost all presented sources.
- scrape posts meta information

Requirements:

- Java: 17 +
- Maven (optional, the wrapper `./mvnw` is included)

Build tool

```bash
./mvnw clean package -DskipTests=true 
```

Usage:

```bash
./skraper --help
```

`TARGET` is either a full URL (the provider is detected automatically) or a provider name followed by a `PATH`.
Run `./skraper --help` for the full list of providers.

```text
usage: [-h] TARGET... [-n LIMIT] [-t TYPE] [-o OUTPUT] [--stdout] [-m] [--info]
       [--since SINCE] [--proxy PROXY] [--timeout TIMEOUT]
       [--parallel-downloads PARALLEL_DOWNLOADS]

  -n LIMIT, --limit LIMIT       posts limit (50 by default)
  -t TYPE, --type TYPE          output type, options: [log, csv, json, xml, yaml]
  -o OUTPUT, --output OUTPUT    output path, '-' writes to stdout
  --stdout                      same as '-o -' (only data goes to stdout, logs go to stderr)
  -m, --media-only              scrape media only
  --info                        print page info instead of posts
  --since SINCE                 stop at the first post older than this ISO-8601 date or instant
  --proxy PROXY                 scheme://[user:password@]host:port (http, https, socks, socks5; SOCKS without credentials)
  --timeout TIMEOUT             connect and read timeout in seconds
  --parallel-downloads N        amount of parallel downloads with --media-only (4 by default)
```

Exit codes: `0` success, `1` runtime failure, `2` invalid arguments.

Examples:

```bash
./skraper https://9gag.com/hot
./skraper reddit /r/memes -n 5 -t csv -o ./reddit/posts
./skraper telegram /durov -t json
./skraper flickr /photos/harrythehawk -t yaml
./skraper pinterest /levato/meme -t xml
./skraper youtube /user/JetBrainsTV/videos --media-only -n 2
./skraper https://bsky.app/profile/bsky.app --info --stdout
./skraper https://t.me/durov --since 2026-12-01 -t json --stdout | jq .
./skraper --proxy http://user:pass@host:port --timeout 20 reddit /r/memes
```

# MCP server

The `mcp` module is a [Model Context Protocol](https://modelcontextprotocol.io) server (stdio) which lets AI agents
read posts, page info and media from all the sources above. Requires Java 17+.

Build the fat jar (`mcp/target/skraper-mcp.jar`):

```bash
./mvnw clean package -DskipTests=true -pl mcp -am
```

Tools:

- `list_providers`: supported providers
- `get_posts(url, limit = 20 (max 100), since?)`: latest posts of a user/community/channel
- `get_page_info(url)`: page/profile info
- `resolve_media(url, type?)`: direct media url
- `download_media(url, dir, type?)`: download media to an absolute directory

Environment variables: `SKRAPER_PROXY` (e.g. `http://user:pass@host:port`), `SKRAPER_TIMEOUT_SECONDS`.

Claude Code:

```bash
claude mcp add skraper -- java -jar /path/skraper-mcp.jar
```

Claude Desktop (`claude_desktop_config.json`):

```json
{
  "mcpServers": {
    "skraper": {
      "command": "java",
      "args": ["-jar", "/path/skraper-mcp.jar"],
      "env": { "SKRAPER_PROXY": "http://user:pass@host:port" }
    }
  }
}
```

# Kotlin Library

## Distribution

Maven:

```xml
<dependency>
    <groupId>ru.sokomishalov.skraper</groupId>
    <artifactId>skrapers</artifactId>
    <version>x.y.z</version>
</dependency>
```

Gradle kotlin dsl:

```kotlin
implementation("ru.sokomishalov.skraper:skrapers:x.y.z")
```

## Usage

### Instantiate specific scraper

As mentioned before, the provider implementation list is:

- [FacebookSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/facebook/FacebookSkraper.kt)
- [InstagramSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/instagram/InstagramSkraper.kt)
- [TwitterSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/twitter/TwitterSkraper.kt)
- [YoutubeSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/youtube/YoutubeSkraper.kt)
- [TikTokSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/tiktok/TikTokSkraper.kt)
- [TelegramSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/telegram/TelegramSkraper.kt)
- [TwitchSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/twitch/TwitchSkraper.kt)
- [RedditSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/reddit/RedditSkraper.kt)
- [NinegagSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/ninegag/NinegagSkraper.kt)
- [PinterestSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/pinterest/PinterestSkraper.kt)
- [FlickrSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/flickr/FlickrSkraper.kt)
- [TumblrSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/tumblr/TumblrSkraper.kt)
- [VimeoSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/vimeo/VimeoSkraper.kt)
- [IFunnySkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/ifunny/IFunnySkraper.kt)
- [CoubSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/coub/CoubSkraper.kt)
- [VkSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/vk/VkSkraper.kt)
- [OdnoklassnikiSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/odnoklassniki/OdnoklassnikiSkraper.kt)
- [PikabuSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/pikabu/PikabuSkraper.kt)
- [BlueskySkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/bluesky/BlueskySkraper.kt)
- [HackerNewsSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/hackernews/HackerNewsSkraper.kt)
- [SubstackSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/substack/SubstackSkraper.kt)
- [RutubeSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/rutube/RutubeSkraper.kt)
- [SoundCloudSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/soundcloud/SoundCloudSkraper.kt)
- [MastodonSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/mastodon/MastodonSkraper.kt)
- [LinkedinSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/linkedin/LinkedinSkraper.kt)
- [WeiboSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/weibo/WeiboSkraper.kt)
- [ThreadsSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/threads/ThreadsSkraper.kt)
- [HabrSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/habr/HabrSkraper.kt)
- [DzenSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/dzen/DzenSkraper.kt)
- [RssSkraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/rss/RssSkraper.kt)

After that usage as simple as is:

```kotlin
val skraper = InstagramSkraper(client = OkHttpSkraperClient())
```

**Important moment:** it is highly recommended to not
use [DefaultBlockingSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/jdk/DefaultBlockingSkraperClient.kt)
. There are some more efficient, non-blocking and resource-friendly implementations
for [SkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/SkraperClient.kt). To use them you just have to put
required dependencies in the classpath.

Current http-client implementation list:

- [DefaultBlockingClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/jdk/DefaultBlockingSkraperClient.kt):
  simple java.net.* blocking api implementation
- [OkHttpSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/okhttp/OkHttpSkraperClient.kt): [okhttp3](https://mvnrepository.com/artifact/com.squareup.okhttp3/okhttp-jvm)
  implementation (artifact `okhttp-jvm`; Android users: `okhttp` / `okhttp-android`)
- [SpringReactiveSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/spring/SpringReactiveSkraperClient.kt): [spring-webflux client](https://mvnrepository.com/artifact/org.springframework/spring-webflux)
  implementation
- [KtorSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/ktor/KtorSkraperClient.kt): [ktor-client-jvm](https://mvnrepository.com/artifact/io.ktor/ktor-client-core-jvm)
  implementation

If no client is passed explicitly, [Skrapers](skrapers/src/main/kotlin/ru/sokomishalov/skraper/Skrapers.kt) singleton
detects the most suitable implementation by classpath automatically.

Each client implementation accepts a pre-configured underlying http client, which is the right place to set up a proxy.
As mentioned [above](#a-note-on-proxies), a decent proxy (e.g. [mobileproxy.space](https://mobileproxy.space/?p=269737))
makes scraping a lot more reliable.

The simplest way is `Skrapers.configure(SkraperClientConfig(proxy = ProxyConfig.parse("http://user:pass@host:port")))`.
Alternatively pass a pre-configured client:

```kotlin
val skraperClient = OkHttpSkraperClient(
    client = OkHttpClient.Builder()
        .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("proxy.mobileproxy.space", 8080)))
        .build()
)
Skrapers.client = skraperClient
```

### Available methods

Each scraper is a class which implements [Skraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/Skraper.kt)
interface:

```kotlin
interface Skraper {
    val client: SkraperClient get() = Skrapers.client
    fun getPosts(path: String): Flow<Post>
    suspend fun getPageInfo(path: String): PageInfo?
    fun supports(url: String): Boolean
    suspend fun resolve(media: Media): Media
}
```

Also, there are some provider-specific kotlin extensions for implementations. You can find them out at the provider
implementation package.

### Usage from plain Java
There is an out-of-box java interop utility class `ru.sokomishalov.skraper.util.JavaInterop`:
```java
class Example {
    public static void main(String[] args) {
      Skraper skraper = new InstagramSkraper();
      List<Post> posts = JavaInterop.limitedFlow(skraper.getPosts("/memes.video"), 10);
      PageInfo info = JavaInterop.callBlocking(cont -> skraper.getPageInfo("/memes.video", cont));
    }
}
```

### Scrape user/community/channel/topic/trend posts

To scrape the latest posts for specific user, channel or trend use skraper like that:

```kotlin
suspend fun main() {
    val skraper = FacebookSkraper()
    val posts = skraper.getUserPosts(username = "memes").take(2).toList() // extension for getPosts()
    // or 
    val postsDetected = Skrapers.getPosts(url = "https://facebook.com/memes") // aggregating singleton
    println(JsonMapper().writerWithDefaultPrettyPrinter().writeValueAsString(posts))
}
```

Received data structure is similar to each other provider's. Output data example:

```json5
[
  {
    "id": "5029851093699104",
    "text": "gotta love em!",
    "publishedAt": 1580744400000,
    "statistics": {
      "likes": 79,
      "comments": 3
    },
    "media": [
      {
        "url": "https://facebook.com/memes/posts/5029851093699104?__xts__%5B0%5D=68.ARA2yRI2YnlXQRKX7Pdphh8ztgvnP11aYE_bZFPNmqLpJZLhwJaG24gDPUTiKDLv-J_E09u2vLjCXalpmEuGSmVR0BkVtcng_i6QV8x5e-aZUv0Mkn1wwKLlhp5NNH6zQWKlqDqRjZrwvcKeUi0unzzulRCHRvDIrbz2leM6PLescFySwMYbMmKFc7ctqaC_F7nJ09Ya0lz9Pqaq_Rh6UsNKom6fqdgHAuoHV894a3QRuyY0BC6fQuXZLOLbRIfEVK3cF9Z5UQiXUYruCySF-WpQEV0k72x6DIjT6B3iovYFnBGHaji9VAx2PByZ-MDs33D1Hz96Mk-O1Pj7zBwO6FvXGhkUJgepiwUOVd0q-pV83rS5EhjtPFDylNoNO2xkDUSIi483p49vumVPWtmab8LX1V6w2anf55kh6pedCXcH3D8rBjz8DaTBnv995u9kk5im-1-HdAGQHyKrCZpaA0QyC-I4oGsCoIJGck3RO8u_SoHcfe2tKjTgPe6j9p1D&__tn__=-R",
        "aspectRatio": 0.864,
        "duration": 10860.000000000
      }
    ]
  },
  {
    "id": "4990218157662398",
    "text": "Interesting",
    "publishedAt": 1580742000000,
    "statistics": {
      "likes": 3092,
      "comments": 514
    },
    "media": [
      {
        "url": "https://scontent.fhrk1-1.fna.fbcdn.net/v/t1.0-0/p526x296/52333452_10157743612509879_529328953723191296_n.png?_nc_cat=1&_nc_ohc=oNMb8_mCbD8AX-w9zeY&_nc_ht=scontent.fhrk1-1.fna&oh=ca8a719518ecfb1a24f871282b860124&oe=5E910D0C",
        "aspectRatio": 0.8960573476702509
      }
    ]
  }
]
```

You can see the full model structure for posts and others [here](skrapers/src/main/kotlin/ru/sokomishalov/skraper/model)

### Scrape user/community/channel/topic/trend info

It is possible to scrape user/channel/trend info for some purposes:

```kotlin
suspend fun main() {
    val skraper = TwitterSkraper()
    val pageInfo = skraper.getUserInfo(username = "memes") // extension for `getPageInfo()`
    // or 
    val pageInfoDetected = Skrapers.getPageInfo(url = "https://twitter.com/memes") // aggregating singleton
    println(JsonMapper().writerWithDefaultPrettyPrinter().writeValueAsString(pageInfo))
}
```

Output:

```json5
{
  "nick": "memes",
  "name": "Memes.com",
  "description": "http://memes.com is your number one website for the funniest content on the web. You will find funny pictures, funny memes and much more.",
  "statistics": {
    "posts": 10848,
    "followers": 154718
  },
  "avatar": {
    "url": "https://pbs.twimg.com/profile_images/824808708332941313/mJ4xM6PH_normal.jpg"
  },
  "cover": {
    "url": "https://abs.twimg.com/images/themes/theme1/bg.png"
  }
}
```

### Resolve provider relative url

Sometimes you need to know direct media link:

```kotlin
suspend fun main() {
    val skraper = InstagramSkraper()
    val info = skraper.resolve(Video(url = "https://www.instagram.com/p/B-flad2F5o7/"))
    val serializer = JsonMapper().writerWithDefaultPrettyPrinter()
    println(serializer.writeValueAsString(info))
}
```

Output:

```json5
{
  "url": "https://scontent-amt2-1.cdninstagram.com/v/t50.2886-16/91508191_213297693225472_2759719910220905597_n.mp4?_nc_ht=scontent-amt2-1.cdninstagram.com&_nc_cat=104&_nc_ohc=27bC52qar_oAX-7J2Zh&oe=5EC0BC52&oh=0aafee2860c540452b76e7b8e336147d",
  "aspectRatio": 0.8010012515644556,
  "thumbnail": {
    "url": "https://scontent-amt2-1.cdninstagram.com/v/t51.2885-15/e35/91435498_533808773845524_5302421141680378393_n.jpg?_nc_ht=scontent-amt2-1.cdninstagram.com&_nc_cat=100&_nc_ohc=8gPAcByc6YAAX_kDBWm&oh=5edf6b9d90d606f9c0e055b7dbcbfa45&oe=5EC0DDE8",
    "aspectRatio": 0.8010012515644556
  }
}
```

### Download media

There is "static" method which allows to download any media from all known implemented sources:

```kotlin
suspend fun main() {
    val tmpDir = Files.createTempDirectory("skraper").toFile()

    val testVideo = Skrapers.download(
        media = Video("https://youtu.be/fjUO7xaUHJQ"),
        destDir = tmpDir,
        filename = "Gandalf"
    )

    val testImage = Skrapers.download(
        media = Image("https://www.pinterest.ru/pin/89509111320495523/"),
        destDir = tmpDir,
        filename = "Do_no_harm"
    )

    println(testVideo)
    println(testImage)
}
```

Output:

```log
/var/folders/sf/hm2h5chx5fl4f70bj77xccsc0000gp/T/skraper8377953374796527777/Gandalf.mp4
/var/folders/sf/hm2h5chx5fl4f70bj77xccsc0000gp/T/skraper8377953374796527777/Do_no_harm.jpg
```

# Telegram bot

To use the bot follow the [link](https://t.me/SkraperBot).
