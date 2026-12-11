# CLAUDE.md - Skraper Project Guide

## Project Overview

Kotlin/Java library and CLI tool for scraping posts and media from various social media sources without authorization or full page rendering. Published to Maven Central as `ru.sokomishalov.skraper:skrapers`.

## Build System

- **Maven** multi-module project (NOT Gradle)
- Modules: `skrapers` (core library), `cli` (CLI tool), `telegram-bot` (Telegram bot), `mcp` (MCP stdio server, fat jar `mcp/target/skraper-mcp.jar`)
- Java 17 target, builds on JDK 25, Maven 3.9+ (wrapper `./mvnw`), Kotlin 2.4.x (version property in root `pom.xml`), surefire 3.x
- CI: GitHub Actions on JDK 25 (temurin)

### Key Commands

```bash
mvn clean test                  # Build and run all tests
mvn clean test -pl skrapers     # Build and test only the core library
mvn test -pl skrapers -Dtest=RedditSkraperTest  # Run a single test class
mvn test -pl skrapers -Dtest='ru/sokomishalov/skraper/internal/parse/*Test'  # package wildcard needs the slash form on surefire 3
mvn clean install -DskipTests   # Install locally without tests
```

### Dependency Versions

All versions are managed as properties in the root `pom.xml`. Update versions there, not in child POMs.

## Architecture

### Core Interface

`Skraper` interface defines: `getPosts(path)`, `getPageInfo(path)`, `supports(url)`, `resolve(media)`.

`Skrapers` singleton aggregates all providers and manages the HTTP client.

### Provider Pattern

Each provider lives in `skrapers/src/main/kotlin/ru/sokomishalov/skraper/provider/<name>/` with:
- `<Name>Skraper.kt` - Main implementation
- `<Name>SkraperExtensions.kt` - Kotlin convenience extensions

Providers scrape by: fetching HTML (jsoup) or JSON APIs, parsing content, emitting `Post` objects via `Flow`.

**Parser split convention:** `<Name>Skraper.kt` holds all I/O (client calls, tokens, pagination); `internal object <Name>Parser` in `<Name>Parser.kt` holds pure, non-suspend parsing functions (no client calls). Parsers are tested offline by `<Name>ParserTest` against fixtures in `skrapers/src/test/resources/fixtures/<name>/` (load with `fixture(path)`; scrub IPs, session ids, cookies and other personal data). `<Name>SkraperTest` stays as the live end-to-end check.

`UrlSkraper` extends `Skraper` for URL-first providers whose targets are arbitrary URLs (RSS, Mastodon, Substack, HackerNews). Domain-less providers (Mastodon, RSS) must stay the last two entries in `Skrapers.initSkrapers()`. Rotating values (tokens, doc ids) are discovered at runtime and cached with `internal/cache/ExpiringCache`. Shared parsing helpers live in `internal/parse/` (counts, embedded JSON, feeds, metadata); do not re-implement them in providers.

### HTTP Client

Pluggable `SkraperClient` interface with optional implementations:
- `JdkSkraperClient` (JDK `HttpURLConnection`, fallback; `DefaultBlockingSkraperClient` is its default-config instance)
- `OkHttpSkraperClient` (OkHttp3)
- `SpringReactiveSkraperClient` (Spring WebFlux)
- `KtorSkraperClient` (Ktor, used in tests)

Proxy and retries: `Skrapers.configure(SkraperClientConfig(proxy = ProxyConfig.parse("http://user:pass@host:port")), retries = 3)` rebuilds the client (wrapped in `RetryingSkraperClient`) and the providers. Matrix: OkHttp = HTTP(S) with auth, SOCKS without credentials; JDK = HTTP with auth (HTTPS tunnelling Basic needs `-Djdk.http.auth.tunneling.disabledSchemes=`), SOCKS without credentials; Spring = HTTP(S) with auth, no SOCKS; Ktor = unauthenticated HTTP only. Unsupported combinations (e.g. SOCKS with credentials) throw `UnsupportedOperationException`, never silently drop settings. `https://` proxy urls are plain-text HTTP CONNECT proxies. ffmpeg downloads (HLS/webm) use HTTP proxies (`FfmpegCliRunner` moves `-http_proxy` into the `http_proxy` env var) and throw `IOException` with a SOCKS proxy. Downloads fail on non-2xx, on a non-zero ffmpeg exit and on HTML instead of media; file names and extensions are sanitized and the target must stay inside `destDir`. `request()` returns 4xx/5xx responses (every client), `download()` throws `HttpStatusException`.

### Data Models

- `Post(id, text, publishedAt, statistics, media, url, author)`; `Author(nick, name, url, avatar)`
- `PageInfo(nick, name, description, statistics, avatar, cover, url)`
- `Media` sealed class: `Image`, `Video`, `Audio`, `UnknownMedia`

## Providers (30 total)

Facebook, Instagram, Twitter, YouTube, TikTok, Telegram, Twitch, Reddit, 9GAG, Pinterest, Flickr, Tumblr, Vimeo, IFunny, Coub, VK, Odnoklassniki, Pikabu, Bluesky, Hacker News, Substack, Habr, Dzen, Rutube, LinkedIn, SoundCloud, Weibo, Threads, Mastodon, RSS

## Testing

- JUnit 5 with parallel execution (`@Execution(ExecutionMode.CONCURRENT)`)
- Base class: `AbstractSkraperTest` in `skrapers/src/test/kotlin/.../provider/`
- Tests hit live endpoints (no mocks) - they can be flaky due to site changes
- Each provider has a test class: `<Name>SkraperTest`

## Code Conventions

- Apache 2.0 license header on all .kt/.java files (enforced by `license-maven-plugin`)
- `@JvmOverloads` on scraper constructors for Java interop
- Extension functions for convenience APIs (e.g., `getUserPosts()`, `getTagPosts()`)
- Internal utilities in `internal/` package (jsoup, serialization, net, etc.)
- Use `emitBatch()` for emitting posts in flows
- Use Jackson's `getString()`, `getInt()`, `getLong()` helpers from `internal/serialization`

## Key Directories

```
skrapers/src/main/kotlin/ru/sokomishalov/skraper/
  Skraper.kt              # Core interface
  Skrapers.kt             # Singleton aggregator
  client/                 # HTTP client abstraction + impls
  model/                  # Post, PageInfo, Media
  provider/               # All 30 provider implementations
  internal/               # Utilities (jsoup, serialization, net, parse/, cache/ExpiringCache, etc.)
skrapers/src/test/kotlin/ru/sokomishalov/skraper/
  provider/               # Test classes per provider
cli/                      # CLI application
telegram-bot/             # Telegram bot Spring Boot app
mcp/                      # MCP stdio server (list_providers, get_posts, get_page_info, resolve_media, download_media)
```
