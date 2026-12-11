Skraper
========
~~Here should be some fancy logo~~

[![Awesome Kotlin Badge](https://kotlin.link/awesome-kotlin.svg)](https://github.com/KotlinBy/awesome-kotlin)
[![Apache License 2](https://img.shields.io/badge/license-ASF2-blue.svg)](https://choosealicense.com/licenses/apache-2.0/)
[![](https://img.shields.io/maven-central/v/ru.sokomishalov.skraper/skrapers)](https://mvnrepository.com/artifact/ru.sokomishalov.skraper/skrapers)
[![](https://img.shields.io/jitpack/v/github/sokomishalov/skraper)](https://jitpack.io/#sokomishalov/skraper)

# Overview

Kotlin/Java library, cli tool and MCP server for scraping posts, page info and media from 30 public sources, built for
two kinds of users:

- AI agents: the [MCP server](#mcp-server) and the [cli](#cli-tool) (json on stdout) give an agent a uniform way to read
  public pages, whatever the site
- JVM applications: the [library](#kotlin-library) (Java 17+, Kotlin coroutines, Java interop included)

Everything is anonymous: no login, no API keys, no page rendering. Based on jsoup, jackson and kotlin-coroutines.

Repository contains:

- [MCP server](#mcp-server)
- [Cli tool](#cli-tool)
- [Kotlin library](#kotlin-library)
- [Development](#development)
- [Telegram bot](#telegram-bot)

Current list of implemented sources (sites change without notice, "partial" means anonymous access gives only a part
of the data):

- [Facebook](https://facebook.com) (partial: page info and the latest post; videos are not resolved)
- [Instagram](https://instagram.com) (partial: profile info only, posts need authorization)
- [Twitter / X](https://twitter.com) (partial: the latest ~5 tweets plus the pinned one)
- [Youtube](https://youtube.com) (videos are not resolved to a direct url)
- [TikTok](https://tiktok.com) (partial: the latest ~11 videos from the creator embed)
- [Telegram](https://t.me)
- [Twitch](https://twitch.tv)
- [Reddit](https://reddit.com) (blocks anonymous requests from many IPs, use a [proxy](#a-note-on-proxies))
- [9GAG](https://9gag.com)
- [Pinterest](https://pinterest.com) (posts come from RSS)
- [Flickr](https://flickr.com)
- [Tumblr](https://tumblr.com)
- [Vimeo](https://vimeo.com) (lists come from RSS, media from the player config; DRM-protected videos can not be resolved)
- [IFunny](https://ifunny.co)
- [Coub](https://coub.com)
- [VK](https://vk.com) (community walls; personal walls and photo/video resolving need authorization)
- [Odnoklassniki](https://ok.ru)
- [Pikabu](https://pikabu.ru) (currently blocked: DDoS-Guard serves a browser challenge to non-browser clients)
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

# MCP server

The `mcp` module is a [Model Context Protocol](https://modelcontextprotocol.io) server (stdio) which lets AI agents
read posts, page info and media from all the sources above. Requires Java 17+.

Download `skraper-mcp.jar` from the [latest release](https://github.com/sokomishalov/skraper/releases/latest)
or build the fat jar yourself (`mcp/target/skraper-mcp.jar`):

```bash
curl -fLO https://github.com/sokomishalov/skraper/releases/latest/download/skraper-mcp.jar
# or
./mvnw clean package -DskipTests=true -pl mcp -am
```

Tools:

- `list_providers`: supported providers
- `get_posts(url, limit = 20 (max 100), since?)`: latest posts of a user/community/channel, newest first
- `get_page_info(url)`: page/profile info
- `resolve_media(url, type?)`: direct media url
- `download_media(url, dir, type?)`: download media to an absolute directory (HLS/webm need `ffmpeg` on PATH)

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

# Cli tool

Prints the posts or the page info of a page as json, csv, xml or yaml to a file or to stdout (so it works in pipes and
for agents), and downloads media with `--media-only`. Takes a full URL or a provider name and a path.

Requirements:

- Java: 17 +
- Maven (optional, the wrapper `./mvnw` is included)

Download `skraper-cli.jar` from the [latest release](https://github.com/sokomishalov/skraper/releases/latest)
and run it with `java -jar skraper-cli.jar`, or build it yourself (the result is `cli/target/cli.jar`):

```bash
./mvnw clean package -DskipTests -pl cli -am
```

Run it with the `./skraper` script (`skraper.cmd` on Windows) or `java -jar cli/target/cli.jar`:

```bash
./skraper --help
```

`TARGET` is either a full URL (the provider is detected automatically) or a provider name followed by a `PATH`.

```text
usage: [-h] TARGET... [-n LIMIT] [-t TYPE] [-o OUTPUT] [--stdout] [-m] [--info] [--since SINCE]
       [--proxy PROXY] [--timeout TIMEOUT] [--parallel-downloads PARALLEL_DOWNLOADS]

optional arguments:
  -h, --help                                show this help message and exit

  -n LIMIT, -l LIMIT, --limit LIMIT         posts limit (50 by default)

  -t TYPE, --type TYPE                      output type, options: log, json, xml, yaml, csv

  -o OUTPUT, --output OUTPUT                output path, '-' writes to stdout (only the data goes
                                            to stdout, logs and progress go to stderr)

  --stdout                                  same as '-o -'

  -m, --media-only                          scrape media only

  --info                                    print page info instead of posts

  --since SINCE                             stop at the first post older than this ISO-8601 date
                                            or instant, e.g. 2026-12-01 or 2026-12-01T10:00:00Z

  --proxy PROXY                             proxy url: scheme://[user:password@]host:port,
                                            schemes: http, https (both a plain-text HTTP CONNECT
                                            proxy), socks, socks5 (without credentials)

  --timeout TIMEOUT                         connect and read timeout in seconds

  --parallel-downloads PARALLEL_DOWNLOADS   amount of parallel downloads for media items if
                                            enabled flag --media-only (4 by default)


positional arguments:
  TARGET                                    TARGET is either a full URL (https://...) or a
                                            provider name followed by a second positional PATH to
                                            user/community/channel/topic/trend; providers:
                                            facebook, instagram, twitter, youtube, tiktok,
                                            telegram, twitch, reddit, 9gag, pinterest, flickr,
                                            tumblr, ifunny, vk, pikabu, vimeo, odnoklassniki,
                                            coub, bluesky, hackernews, substack, habr, dzen,
                                            rutube, linkedin, soundcloud, weibo, threads,
                                            mastodon, rss
```

Exit codes: `0` success, `1` runtime failure, `2` invalid arguments.

Examples:

```bash
./skraper https://9gag.com/hot
./skraper telegram /durov -n 5 -t csv -o ./telegram/posts
./skraper flickr /photos/harrythehawk -t yaml
./skraper pinterest /levato/meme -t xml
./skraper youtube /user/JetBrainsTV/videos --media-only -n 2
./skraper https://bsky.app/profile/bsky.app --info -t json --stdout
./skraper https://t.me/durov --since 2026-12-01 -t json --stdout | jq .
./skraper --proxy http://user:pass@host:port --timeout 20 reddit /r/memes
```

# Kotlin library

Requires Java 17+.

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

### Url-first api

The [Skrapers](skrapers/src/main/kotlin/ru/sokomishalov/skraper/Skrapers.kt) singleton aggregates all providers and
picks the right one by url:

```kotlin
suspend fun main() {
    val posts = Skrapers.getPosts(url = "https://bsky.app/profile/bsky.app").take(2).toList()
    val info = Skrapers.getPageInfo(url = "https://t.me/durov")
    val skraper = Skrapers.findSuitable("https://news.ycombinator.com/") // Skraper? (null for unknown urls)
    println(Skrapers.available().size) // all providers
}
```

- `getPosts(url): Flow<Post>`: empty flow when no provider supports the url
- `getPageInfo(url): PageInfo?`: null when no provider supports the url
- `resolve(media): Media`: media page url to a direct media url, see [below](#resolve-media)
- `download(media, destDir, filename, headers): File`: see [below](#download-media)
- `findSuitable(url): Skraper?` and `available(): List<Skraper>`
- `configure(config, retries)`: client settings, see [below](#http-clients)

### Specific scrapers

Each provider is a class which implements the [Skraper](skrapers/src/main/kotlin/ru/sokomishalov/skraper/Skraper.kt)
interface (`TelegramSkraper`, `BlueskySkraper`, `HackerNewsSkraper`, `NinegagSkraper`, `RutubeSkraper`, ... in
[provider](skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider)), paths are relative to the site:

```kotlin
interface Skraper {
    val client: SkraperClient get() = Skrapers.client
    fun getPosts(path: String): Flow<Post>
    suspend fun getPageInfo(path: String): PageInfo?
    fun supports(url: String): Boolean
    suspend fun resolve(media: Media): Media
}
```

Providers whose targets are arbitrary urls (RSS, Mastodon, Substack, Hacker News) also implement `UrlSkraper`
(`getPostsByUrl`, `getPageInfoByUrl`).

Providers also have kotlin extensions with friendlier names, they live next to the provider:

```kotlin
suspend fun main() {
    val telegram = TelegramSkraper()
    val posts = telegram.getChannelPosts(channel = "durov").take(2).toList() // extension for getPosts()
    val info = BlueskySkraper().getUserInfo(handle = "bsky.app")             // extension for getPageInfo()
    val top = HackerNewsSkraper().getTopPosts().take(5).toList()
}
```

### Data model

See [model](skrapers/src/main/kotlin/ru/sokomishalov/skraper/model).

- `Post(id, text, publishedAt: Instant?, statistics: PostStatistics, media: List<Media>, url, author: Author?)`;
  `PostStatistics(likes, reposts, comments, views)`
- `Author(nick, name, url, avatar: Image?)`
- `PageInfo(nick, name, description, statistics: PageStatistics?, avatar, cover, url)`;
  `PageStatistics(posts, followers, following)`
- `Media` is a sealed class: `Image(url, aspectRatio)`, `Video(url, aspectRatio, thumbnail, duration)`,
  `Audio(url, duration)`, `UnknownMedia(url)`

Fields which a source does not provide are `null`.

### Scrape posts

```kotlin
suspend fun main() {
    val posts = Skrapers.getPosts(url = "https://bsky.app/profile/bsky.app").take(2).toList()
    println(JsonMapper().registerModule(JavaTimeModule()).writerWithDefaultPrettyPrinter().writeValueAsString(posts))
}
```

Received data structure is the same for every provider. Output data example (`./skraper https://bsky.app/profile/bsky.app -n 2 -t json --stdout`, the second of two posts):

```json5
[
  {
    "id": "3n46ds64z7k2a",
    "text": "First Bluesky user to appear on THE FALL AND RISE OF REGGIE DINKINS",
    "publishedAt": "2026-12-08T17:11:52.014Z",
    "statistics": {
      "likes": 1180,
      "reposts": 75,
      "comments": 24,
      "views": null
    },
    "media": [],
    "url": "https://bsky.app/profile/bsky.app/post/3n46ds64z7k2a",
    "author": {
      "nick": "bsky.app",
      "name": "Bluesky",
      "url": "https://bsky.app/profile/bsky.app",
      "avatar": {
        "type": "image",
        "url": "https://cdn.bsky.app/img/avatar/plain/did:plc:z72i7hdynmk6r22z27h6tvur/bafkreihwihm6kpd6zuwhhlro75p5qks5qtrcu55jp3gddbfjsieiv7wuka",
        "aspectRatio": null
      }
    }
  }
]
```

A post with media looks like this (`./skraper https://9gag.com/hot -n 1 -t json --stdout`):

```json5
{
  "id": "aXLbwKD",
  "text": "Dirty old trick",
  "publishedAt": "2026-12-11T16:58:45Z",
  "statistics": { "likes": 177, "reposts": null, "comments": 88, "views": null },
  "media": [
    {
      "type": "video",
      "url": "https://img-9gag-fun.9cache.com/photo/aXLbwKD_460sv.mp4",
      "aspectRatio": 0.46938775510204084,
      "thumbnail": null,
      "duration": 54.000000000
    }
  ],
  "url": "http://9gag.com/gag/aXLbwKD",
  "author": null
}
```

### Scrape page info

```kotlin
suspend fun main() {
    val info = Skrapers.getPageInfo(url = "https://bsky.app/profile/bsky.app")
    // or BlueskySkraper().getUserInfo(handle = "bsky.app")
    println(JsonMapper().writerWithDefaultPrettyPrinter().writeValueAsString(info))
}
```

Output (`./skraper https://bsky.app/profile/bsky.app --info -t json --stdout`):

```json5
{
  "nick": "bsky.app",
  "name": "Bluesky",
  "description": "official Bluesky account (check username)\n\nBugs, feature requests, feedback: support@bsky.app",
  "statistics": {
    "posts": 936,
    "followers": 36126351,
    "following": 60
  },
  "avatar": {
    "type": "image",
    "url": "https://cdn.bsky.app/img/avatar/plain/did:plc:z72i7hdynmk6r22z27h6tvur/bafkreihwihm6kpd6zuwhhlro75p5qks5qtrcu55jp3gddbfjsieiv7wuka",
    "aspectRatio": null
  },
  "cover": {
    "type": "image",
    "url": "https://cdn.bsky.app/img/banner/plain/did:plc:z72i7hdynmk6r22z27h6tvur/bafkreichzyovokfzmymz36p5jibbjrhsur6n7hjnzxrpbt5jaydp2szvna",
    "aspectRatio": null
  },
  "url": "https://bsky.app/profile/bsky.app"
}
```

### Resolve media

Sometimes a post only links a media page and you need the direct media link:

```kotlin
suspend fun main() {
    val resolved = Skrapers.resolve(Video(url = "https://9gag.com/gag/aXLbwKD"))
    println(resolved)
}
```

Output:

```log
Video(url=https://img-9gag-fun.9cache.com/photo/aXLbwKD_460sv.mp4, aspectRatio=0.46938775510204084, thumbnail=null, duration=PT54S)
```

An already direct url (one with a file extension) and a url which no provider can resolve are returned unchanged.

### Download media

`Skrapers.download` downloads any media from all implemented sources (resolving it first):

```kotlin
suspend fun main() {
    val tmpDir = Files.createTempDirectory("skraper").toFile()
    val post = Skrapers.getPosts("https://9gag.com/hot").first()

    val file = Skrapers.download(
        media = post.media.first(),
        destDir = tmpDir,
        filename = "meme",
        headers = mapOf("Referer" to "https://9gag.com/") // optional extra request headers
    )

    println(file)
}
```

Output:

```log
/var/folders/sf/hm2h5chx5fl4f70bj77xccsc0000gp/T/skraper8377953374796527777/meme.mp4
```

- The file is always created directly in `destDir` (created if missing). `filename` is sanitized: characters other than
  letters, digits and `._-` become `_`, the name is capped at 200 UTF-8 bytes. The extension comes from the media url
  when it is 1-8 letters/digits, otherwise a default per type is used (`png`, `mp4`, `mp3`, `bin`).
- `headers` (e.g. `User-Agent`, `Referer`) are sent with the media request; ffmpeg gets them too.
- HLS (`m3u8`, e.g. Rutube or Bluesky videos) and `webm` media are converted to mp4 with `ffmpeg`, which has to be on `PATH`.
- It throws `IOException` on a failed request (`HttpStatusException` for a non-2xx response), when the response is an
  HTML page instead of media, on a non-zero ffmpeg exit (the partial file is removed), for HLS/webm over a SOCKS
  proxy (ffmpeg can't use it) and when the target would end up outside `destDir` (e.g. a symlink).

### HTTP clients

Pluggable [SkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/SkraperClient.kt) implementations:

- [JdkSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/jdk/JdkSkraperClient.kt): simple
  java.net.* blocking implementation, the fallback when nothing else is on the classpath
  (`DefaultBlockingSkraperClient` is its instance with the default config)
- [OkHttpSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/okhttp/OkHttpSkraperClient.kt): [okhttp3](https://mvnrepository.com/artifact/com.squareup.okhttp3/okhttp-jvm)
  implementation (artifact `okhttp-jvm`; Android users: `okhttp` / `okhttp-android`)
- [SpringReactiveSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/spring/SpringReactiveSkraperClient.kt): [spring-webflux client](https://mvnrepository.com/artifact/org.springframework/spring-webflux)
  implementation
- [KtorSkraperClient](skrapers/src/main/kotlin/ru/sokomishalov/skraper/client/ktor/KtorSkraperClient.kt): [ktor-client-jvm](https://mvnrepository.com/artifact/io.ktor/ktor-client-core-jvm)
  implementation

The `Skrapers` singleton detects the client by classpath: put the dependencies of the one you want on the classpath
(a `SkraperClient` registered through `ServiceLoader` wins, then Ktor, OkHttp, Spring WebClient, JDK). The JDK client
blocks threads, so prefer one of the others.

Settings (proxy, timeouts, redirects) and retries are applied to all providers at once:

```kotlin
Skrapers.configure(
    config = SkraperClientConfig(
        proxy = ProxyConfig.parse("http://user:pass@host:port"),
        connectTimeout = Duration.ofSeconds(10),
        readTimeout = Duration.ofSeconds(30),
        followRedirects = true
    ),
    retries = 3 // max attempts per request, 1 = no retries
)
```

The client is wrapped in `RetryingSkraperClient`: it retries IO errors and 429/500/502/503/504 responses with
exponential backoff, a numeric `Retry-After` header wins (both are capped at 30 s). Proxy support differs between
clients, see [a note on proxies](#a-note-on-proxies).

To use a client you configured yourself, pass it to a provider or replace the singleton's client (providers created
before that keep the old one, so reassign `Skrapers.providers` or use `configure` instead):

```kotlin
val client = OkHttpSkraperClient(client = OkHttpClient.Builder().build())
val telegram = TelegramSkraper(client = client)
Skrapers.client = client
```

### Usage from plain Java

There is an out-of-box java interop utility class `ru.sokomishalov.skraper.util.JavaInterop`:

```java
class Example {
    public static void main(String[] args) {
        Skraper skraper = new TelegramSkraper();
        List<Post> posts = JavaInterop.limitedFlow(skraper.getPosts("/durov"), 10);
        PageInfo info = JavaInterop.callBlocking(cont -> skraper.getPageInfo("/durov", cont));
    }
}
```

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
If that happens, please let me know via an issue. The nightly providers report in GitHub Actions shows which providers
work right now.

# Development

Build with tests: `./mvnw clean verify`. The default test run is offline: parser tests on fixtures, clients, cli and
mcp. Live provider tests hit the real sites, they are tagged `live` and run with `./mvnw test -pl skrapers -Plive`.
In CI the live tests never fail a pull request: they post a per-provider status table as a PR comment and run nightly
on master. Provider and parser conventions are described in [CLAUDE.md](CLAUDE.md).

Releases are cut from master with `.github/scripts/release.sh <version> <next-snapshot> [notes-file]`, e.g.
`.github/scripts/release.sh 0.16.0 0.17.0-SNAPSHOT notes.md`. It sets the version, deploys `skrapers` to Maven Central
(needs the GPG key and the `central` credentials in `~/.m2/settings.xml`), tags, creates the GitHub release with
`skraper-cli.jar` and `skraper-mcp.jar` attached, and bumps master to the next snapshot. Every step is skipped when it
is already done, so a failed release is finished by running the same command again.

# Telegram bot

To use the bot follow the [link](https://t.me/SkraperBot).
