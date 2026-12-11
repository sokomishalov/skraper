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

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import ru.sokomishalov.skraper.client.HttpMethodType.POST
import ru.sokomishalov.skraper.client.HttpRequest
import ru.sokomishalov.skraper.client.HttpResponse
import ru.sokomishalov.skraper.client.SkraperClient
import ru.sokomishalov.skraper.fixture
import ru.sokomishalov.skraper.internal.serialization.readJsonNodes
import java.io.IOException
import java.net.URLDecoder

class ThreadsSkraperOfflineTest {

    private val docId = "30107554115601131"
    private val bundle = fixture("threads/profile-bundle.js")
    private val bundleWithNewFlag = bundle.replace(
        "\"BarcelonaIsLoggedIn.relayprovider\",",
        "\"BarcelonaIsLoggedIn.relayprovider\",\"BarcelonaHasBrandNewThing.relayprovider\","
    )
    private val bundleWithOldDocId = bundle.replace("a.exports=\"$docId\"", "a.exports=\"11111111111111111\"")

    /**
     * Serves the profile shell, its bundles (the op bundle's body changes per discovery, see [opBundles]) and a graphql endpoint that
     * only answers [docId] with every flag of [requiredFlags]; the first feed page links to an empty second one.
     */
    private class FakeClient(
        private val opBundles: List<String>,
        private val docId: String,
        private val requiredFlags: Set<String>,
        private val shell: String = fixture("threads/zuck-shell.html"),
        private val failingUrls: Set<String> = emptySet(),
    ) : SkraperClient {
        val requests = mutableListOf<HttpRequest>()
        var discoveries = 0
            private set

        val graphqlForms get() = requests.filter { it.method == POST }.map { form(it) }

        override suspend fun request(request: HttpRequest): HttpResponse {
            requests += request
            val url = request.url
            if (url in failingUrls) throw IOException("bundle unavailable: $url")
            return when {
                url == "https://www.threads.com/@zuck" -> ok(shell)
                url.contains("/idRgniQpNIoGCCFz6GZw") -> ok(opBundles[minOf(discoveries++, opBundles.size - 1)])
                url.startsWith("https://static.cdninstagram.com/rsrc.php/") -> ok("/*FB_PKG_DELIM*/")
                url == "https://www.threads.com/api/graphql" && request.method == POST -> graphql(form(request))
                else -> HttpResponse(status = 404)
            }
        }

        private fun graphql(form: Map<String, String>): HttpResponse {
            if (form["doc_id"] != docId) return HttpResponse(status = 400, body = """{"errors":[{"message":"The GraphQL document with ID ${form["doc_id"]} was not found.","severity":"CRITICAL"}]}""".toByteArray())
            val variables = form["variables"].readJsonNodes()!!
            val missing = requiredFlags.filterNot { variables.has("__relay_internal__pv__Barcelona${it}relayprovider") }
            if (missing.isNotEmpty()) return ok("""{"errors":[{"message":"A server error missing_required_variable_value occured. Check server logs for details.","severity":"CRITICAL","code":1675012}]}""")
            return when {
                variables.get("after")?.isNull == false -> ok("""{"data":{"mediaData":{"edges":[],"page_info":{"end_cursor":null,"has_next_page":false}}}}""")
                else -> ok(fixture("threads/zuck-feed.json"))
            }
        }

        private fun ok(body: String) = HttpResponse(body = body.toByteArray())

        companion object {
            fun form(request: HttpRequest): Map<String, String> = request.body!!.toString(Charsets.UTF_8).split('&').associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
        }
    }

    private val realFlags = ThreadsParser.parseOperation(bundle, "BarcelonaProfileThreadsTabRefetchableDirectQuery")!!.flags.toSet()

    @Test
    fun `supports threads hosts only`() {
        val skraper = ThreadsSkraper()

        assertTrue(skraper.supports("https://www.threads.com/@zuck"))
        assertTrue(skraper.supports("https://threads.com/@zuck"))
        assertTrue(skraper.supports("https://www.threads.net/@zuck"))
        assertTrue(skraper.supports("https://threads.net/@zuck/post/Dgps-VkkfXs"))
        assertFalse(skraper.supports("https://evilthreads.com/@zuck"))
        assertFalse(skraper.supports("https://threads.com.example.org/@zuck"))
        assertFalse(skraper.supports("https://example.com/threads.com/@zuck"))
    }

    @Test
    fun `posts are fetched with discovered doc id flags and lsd and follow the cursor`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags)

        val posts = ThreadsSkraper(client).getPosts("/@zuck").toList()

        assertEquals(5, posts.size)
        assertEquals(1, client.discoveries)
        val forms = client.graphqlForms
        assertEquals(2, forms.size)
        assertEquals(docId, forms[0]["doc_id"])
        assertEquals("SCRUBBED_LSD_TOKEN", forms[0]["lsd"])
        val variables = forms[0]["variables"].readJsonNodes()!!
        assertEquals("63055343223", variables.get("userID").asText())
        assertFalse(variables.get("__relay_internal__pv__BarcelonaIsLoggedInrelayprovider").asBoolean())
        assertTrue(variables.get("__relay_internal__pv__BarcelonaIsDesktoprelayprovider").asBoolean())
        assertTrue(forms[1]["variables"].orEmpty().contains("\"after\":\"AQHTroQdyKtXlxEbm1K6ZWX1pXsn6iKqA6SazwWebI"))
        val graphqlRequest = client.requests.first { it.method == POST }
        assertEquals("SCRUBBED_LSD_TOKEN", graphqlRequest.headers["X-FB-LSD"])
        assertEquals("238260118697367", graphqlRequest.headers["X-IG-App-ID"])
        assertEquals("application/x-www-form-urlencoded", graphqlRequest.headers["Content-Type"])
    }

    @Test
    fun `stale doc id is rediscovered once`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundleWithOldDocId, bundle), docId = docId, requiredFlags = realFlags)

        val posts = ThreadsSkraper(client).getPosts("/@zuck").toList()

        assertEquals(5, posts.size)
        assertEquals(2, client.discoveries)
        assertEquals(listOf("11111111111111111", docId, docId), client.graphqlForms.map { it["doc_id"] })
    }

    @Test
    fun `missing_required_variable_value refreshes the flag list once`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundle, bundleWithNewFlag), docId = docId, requiredFlags = realFlags + "HasBrandNewThing")

        val posts = ThreadsSkraper(client).getPosts("/@zuck").toList()

        assertEquals(5, posts.size)
        assertEquals(2, client.discoveries)
        val variables = client.graphqlForms.map { it["variables"].orEmpty() }
        assertFalse("BarcelonaHasBrandNewThingrelayprovider" in variables[0])
        assertTrue("BarcelonaHasBrandNewThingrelayprovider" in variables[1])
    }

    @Test
    fun `persistent graphql error fails after a single retry`() {
        val client = FakeClient(opBundles = listOf(bundleWithOldDocId), docId = docId, requiredFlags = realFlags)

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { ThreadsSkraper(client).getPosts("/@zuck").toList() }
        }

        assertTrue(error.message.orEmpty().contains("was not found"), error.message)
        assertTrue(error.message.orEmpty().contains("HTTP 400"), error.message)
        assertEquals(2, client.discoveries)
        assertEquals(2, client.graphqlForms.size)
    }

    @Test
    fun `failed discovery scans a capped number of bundles once and is not retried`() {
        // 150 extra bundles, none defining the operation (as if it were lazy-loaded); the op bundle itself is dropped from the shell
        val extra = (1..150).joinToString(",") { "\"https:\\/\\/static.cdninstagram.com\\/rsrc.php\\/v4\\/x$it\\/r\\/b$it.js\"" }
        val shell = fixture("threads/zuck-shell.html")
            .replace("idRgniQpNIoGCCFz6GZw", "noOperationHere")
            .replace("</body>", "<script type=\"application/json\">{\"more\":[$extra]}</script></body>")
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags, shell = shell)

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { ThreadsSkraper(client).getPosts("/@zuck").toList() }
        }

        assertTrue(error.message.orEmpty().contains("was not found in the last 100 web app bundles"), error.message)
        val bundleRequests = client.requests.filter { it.url.startsWith("https://static.cdninstagram.com/rsrc.php/") }
        assertEquals(100, bundleRequests.size)
        assertEquals(100, bundleRequests.map { it.url }.distinct().size)
        assertTrue(bundleRequests.first().url.endsWith("/b150.js"), bundleRequests.first().url)
        assertTrue(client.graphqlForms.isEmpty())
    }

    @Test
    fun `a failing bundle is skipped during discovery`() = runBlocking {
        // bundles are scanned from the end: the appended broken bundle is tried first and must not abort the discovery
        val broken = "https://static.cdninstagram.com/rsrc.php/v4/x0/r/broken.js"
        val shell = fixture("threads/zuck-shell.html")
            .replace("</body>", "<script type=\"application/json\">{\"more\":[\"${broken.replace("/", "\\/")}\"]}</script></body>")
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags, shell = shell, failingUrls = setOf(broken))

        val posts = ThreadsSkraper(client).getPosts("/@zuck").toList()

        assertEquals(5, posts.size)
        assertTrue(client.requests.any { it.url == broken })
    }

    @Test
    fun `profile page without user id is an error`() {
        val shell = fixture("threads/zuck-shell.html").replace("\"user_id\":\"63055343223\"", "\"uid\":\"63055343223\"")
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags, shell = shell)

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { ThreadsSkraper(client).getPosts("/@zuck").toList() }
        }

        assertTrue(error.message.orEmpty().contains("has no user id"), error.message)
    }

    @Test
    fun `login page an unknown user is redirected to gives no posts`() = runBlocking {
        val login = """<html><head><meta property="og:title" content="Threads" /></head><body>
            <script>{"define":[["LSD",[],{"token":"SCRUBBED_LSD_TOKEN"},323]]}</script></body></html>"""
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags, shell = login)

        assertTrue(ThreadsSkraper(client).getPosts("/@zuck").toList().isEmpty())
        assertTrue(client.graphqlForms.isEmpty())
    }

    @Test
    fun `session is cached between calls`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags)
        val skraper = ThreadsSkraper(client)

        skraper.getPosts("/@zuck").toList()
        skraper.getPosts("/@zuck").toList()

        assertEquals(1, client.discoveries)
    }

    @Test
    fun `page info comes from the profile shell without graphql`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags)

        val info = ThreadsSkraper(client).getPageInfo("/@zuck")

        assertEquals("zuck", info?.nick)
        assertEquals(1, client.requests.size)
        assertEquals("navigate", client.requests.single().headers["Sec-Fetch-Mode"])
    }

    @Test
    fun `unknown user gives no posts`() = runBlocking {
        val client = FakeClient(opBundles = listOf(bundle), docId = docId, requiredFlags = realFlags)

        val posts = ThreadsSkraper(client).getPosts("/@nobody").toList()

        assertTrue(posts.isEmpty())
        assertTrue(client.graphqlForms.isEmpty())
    }
}
