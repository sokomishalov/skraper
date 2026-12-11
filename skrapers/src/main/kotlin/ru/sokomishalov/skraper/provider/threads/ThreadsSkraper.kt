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
package ru.sokomishalov.skraper.provider.threads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import ru.sokomishalov.skraper.Skraper
import ru.sokomishalov.skraper.Skrapers
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.internal.cache.ExpiringCache
import ru.sokomishalov.skraper.internal.consts.DEFAULT_HEADERS
import ru.sokomishalov.skraper.internal.iterable.emitBatch
import ru.sokomishalov.skraper.internal.net.urlHostOrNull
import ru.sokomishalov.skraper.internal.serialization.JSON_MAPPER
import ru.sokomishalov.skraper.model.Media
import ru.sokomishalov.skraper.model.PageInfo
import ru.sokomishalov.skraper.model.Post
import java.net.URLEncoder
import java.time.Duration

/**
 * Threads (threads.com, formerly threads.net) profiles, anonymously.
 *
 * Paths are profile paths: `/@zuck` (or a full `https://www.threads.com/@zuck` url via [Skrapers]). The numeric user id is read
 * from the profile page itself, so no id has to be supplied. Only the first path segment counts: a post url such as
 * `/@zuck/post/<code>` yields the whole profile feed of `@zuck`, not that single post.
 *
 * Posts come from the web app's GraphQL endpoint. Its moving parts (LSD token, the operation's doc id and the relay-provider
 * flags its query requires) are discovered from the profile page and its JS bundles (the last [MAX_SCANNED_BUNDLES] only),
 * cached for an hour and rediscovered once when Threads rejects a request made with them. A failed discovery is not retried.
 */
open class ThreadsSkraper @JvmOverloads constructor(
    override val client: SkraperClient = Skrapers.client
) : Skraper {

    private class Session(val lsd: String, val docId: String, val flags: Map<String, Boolean>)

    private val sessions = ExpiringCache<String, Session>(ttl = SESSION_TTL)

    override fun getPosts(path: String): Flow<Post> = flow {
        val shell = fetchShell(path) ?: return@flow
        val userId = ThreadsParser.parseUserId(shell) ?: run {
            // unknown users are redirected to the login page (no profile Open Graph): no posts; a real profile without the id is a layout change
            if (ThreadsParser.parsePageInfo(shell) == null) return@flow
            error("Threads profile page of ${ThreadsParser.profileUrl(path)} has no user id: the page layout has probably changed")
        }
        var cursor: String? = null
        val seenCursors = mutableSetOf<String>()
        do {
            val page = fetchFeedPage(shell, userId, cursor)
            emitBatch(page.posts) { this }
            cursor = page.nextCursor?.takeIf { page.posts.isNotEmpty() && seenCursors.add(it) }
        } while (cursor != null)
    }

    override suspend fun getPageInfo(path: String): PageInfo? {
        return fetchShell(path)?.let { ThreadsParser.parsePageInfo(it) }
    }

    override fun supports(url: String): Boolean {
        return url.urlHostOrNull() in HOSTS
    }

    /** Post media are direct CDN urls already. */
    override suspend fun resolve(media: Media): Media = media

    /** The profile page; `Sec-Fetch-Mode: navigate` makes Threads render the route props that carry the user id. */
    private suspend fun fetchShell(path: String): String? {
        val response = client.request(HttpRequest(url = ThreadsParser.profileUrl(path), headers = SHELL_HEADERS))
        return response.body?.takeIf { response.status in 200..299 }?.toString(Charsets.UTF_8)
    }

    /**
     * One page of the profile feed. A failed request (stale doc id, `missing_required_variable_value` after a flag-list change,
     * rejected token) drops the cached session, rediscovers it from [shell]'s bundles and repeats the request once.
     * A failed discovery ([DiscoveryException]) propagates at once: rescanning the same bundles would not find more.
     */
    private suspend fun fetchFeedPage(shell: String, userId: String, cursor: String?): ThreadsParser.FeedPage {
        val loader: suspend () -> Session = { discoverSession(shell) }
        val request: suspend (Session) -> ThreadsParser.FeedPage = { session -> requestFeedPage(session, userId, cursor) }
        val session = sessions.getOrPut(FEED_OPERATION, loader)
        return try {
            request(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            sessions.invalidate(FEED_OPERATION)
            request(sessions.getOrPut(FEED_OPERATION, loader))
        }
    }

    private suspend fun requestFeedPage(session: Session, userId: String, cursor: String?): ThreadsParser.FeedPage {
        val (status, body) = graphql(session, variables(session, userId, cursor))
        return ThreadsParser.parseFeed(body) ?: error(
            "Threads $FEED_OPERATION failed (HTTP $status): " + ThreadsParser.parseErrors(body).ifEmpty { listOf(body.take(200)) }.joinToString("; ")
        )
    }

    /** Status and body of a GraphQL POST. */
    private suspend fun graphql(session: Session, variables: Map<String, Any?>): Pair<Int, String> {
        val form = mapOf(
            "lsd" to session.lsd,
            "doc_id" to session.docId,
            "variables" to JSON_MAPPER.writeValueAsString(variables),
            "fb_api_req_friendly_name" to FEED_OPERATION,
        ).entries.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, "UTF-8")}" }

        val response = client.request(
            HttpRequest(
                url = GRAPHQL_URL,
                method = POST,
                headers = DEFAULT_HEADERS + mapOf(
                    "Content-Type" to "application/x-www-form-urlencoded",
                    "X-FB-LSD" to session.lsd,
                    "X-IG-App-ID" to APP_ID,
                    "Sec-Fetch-Site" to "same-origin",
                    "Origin" to ThreadsParser.WEB_URL,
                ),
                body = form.toByteArray(Charsets.UTF_8),
            )
        )
        return response.status to response.body?.toString(Charsets.UTF_8).orEmpty()
    }

    private fun variables(session: Session, userId: String, cursor: String?): Map<String, Any?> {
        return linkedMapOf<String, Any?>(
            "userID" to userId,
            "first" to PAGE_SIZE,
            "after" to cursor,
            "before" to null,
            "last" to null,
            "allow_page_info_for_lox_user" to true,
            "has_profile_inline_ghost_posts" to false,
        ) + session.flags.map { (name, value) -> "__relay_internal__pv__Barcelona${name}relayprovider" to value }
    }

    /**
     * LSD token from the shell; doc id and required flags from the first bundle defining the operation, scanning at most the last
     * [MAX_SCANNED_BUNDLES] bundles from the end (the route bundles that hold the profile queries come last).
     * Flags the bundle names but the seed doesn't know are sent as `false`.
     */
    private suspend fun discoverSession(shell: String): Session {
        val lsd = ThreadsParser.parseLsd(shell) ?: throw DiscoveryException("Threads LSD token was not found in the profile page")
        for (bundle in ThreadsParser.parseBundleUrls(shell).takeLast(MAX_SCANNED_BUNDLES).asReversed()) {
            // one unavailable bundle must not abort the discovery: skip it like an unrelated one
            val js = try {
                client.request(HttpRequest(url = bundle)).body?.toString(Charsets.UTF_8)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            val operation = ThreadsParser.parseOperation(js, FEED_OPERATION) ?: continue
            val flags = LinkedHashMap(SEED_FLAGS)
            operation.flags.forEach { flags.putIfAbsent(it, false) }
            flags[LOGGED_IN_FLAG] = false
            return Session(lsd = lsd, docId = operation.docId, flags = flags)
        }
        throw DiscoveryException("Threads $FEED_OPERATION was not found in the last $MAX_SCANNED_BUNDLES web app bundles")
    }

    /** Session discovery failed: not a stale session, so it is not retried. */
    private class DiscoveryException(message: String) : IllegalStateException(message)

    companion object {
        private const val GRAPHQL_URL = "${ThreadsParser.WEB_URL}/api/graphql"
        private const val APP_ID = "238260118697367"
        private val HOSTS = setOf("threads.com", "www.threads.com", "threads.net", "www.threads.net")
        private const val FEED_OPERATION = "BarcelonaProfileThreadsTabRefetchableDirectQuery"
        private const val LOGGED_IN_FLAG = "IsLoggedIn"
        private const val PAGE_SIZE = 10
        private const val MAX_SCANNED_BUNDLES = 100
        private val SESSION_TTL: Duration = Duration.ofHours(1)

        private val SHELL_HEADERS = DEFAULT_HEADERS + mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Dest" to "document",
        )

        /**
         * Relay-provider flag values of the logged-out web app (2026-12-11), keyed by `<Name>` of `Barcelona<Name>.relayprovider`.
         * Only values: which flags are sent is the union of these and the ones the live bundle names.
         */
        private val SEED_FLAGS: Map<String, Boolean> = (
            "HasProfileInlineGhostPosts0,IsLoggedIn0,ShouldFetchPostAuthorFullName0,HasLocalPopularInLabel0,HasLocalTrendLabelInFeed0," +
                "HasInlineReplyComposer0,HasDearAlgoConsumption1,HasMetaAiContentAttachments0,HasMWRConsumption0,MessagesHasLiveChatMessaging1," +
                "HasEventBadge0,HasAMAConsumption0,MessagingHasMetaAIBot1,HasMembersOnlyReplyConsumption1,GenAIRepliesEnabled0," +
                "QuotedPostParentCaptionEnabled1,HasNativeIGVideos0,IsSearchDiscoveryEnabled0,HasCommunities1,HasGameScoreShare1," +
                "HasMiddlemistConsumption0,HasPublicViewCountCard1,HasRankedLists0,HasCommunityEmojiUpdateCard1,HasCommunityEntityCard1," +
                "HasCommunityIntroCard0,HasCommunityChampionCard1,HasCommunityFounderCard1,HasScorecardCommunity1,HasSportTeamAllegianceCard1," +
                "HasStitchedAttachment0,HasNewspaperLinkStyle0,HasMessaging1,HasProfileUpdatePost0,HasLiveChatHostlessUI1," +
                "HasLiveChatCardRedesign0,HasThreadsFriendsApplication1,HasSpoilersDwell0,OptionalCookiesEnabled1,ShouldFulfillLightboxQuery1," +
                "HasUnseenReplies0,HasWebFavicons0,IsCrawler0,HasDearAlgoWebProduction0,HasCommunityTopContributors0,IsDesktop1," +
                "HasTopLevelSaveButton1,HasUFINotInterested0,HasCustomLikesConsumption1,HasViewerReplied1,HasPrivateRepliesDeprecation0," +
                "HasGhostPostEmojiActivation0,HasGhostPostProduction1,HasKeyboardShortcuts1,HasNewsletterLinkPreview0,HasMiddlemistCreation0," +
                "IsLoggedOutShareTestEnabled1,HasAdditionalLikeCount0,HasPodcastTranscriptConsumption1,HasPodcastV2Consumption1," +
                "HasInsightsMetricShareCard0,HasPublicViewCountShareCard1,HasScorecardReminder1,ShouldShowFediverseM075Features1,IsInternalUser0"
            )
            .split(',')
            .associate { it.dropLast(1) to (it.last() == '1') }
    }
}
