package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StreamtapeResolverTest {
    private val real = "https://streamtape.com/get_video?id=abc123XYZ&expires=1762470000&ip=F0uOE0qNKRSHFN&token=REALtoken9"
    private val realAssignment =
        "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ " +
            "('xcd?id=abc123XYZ&expires=1762470000&ip=F0uOE0qNKRSHFN&token=REALtoken9').substring(2).substring(1);"

    // An older robotlink assignment with another token: the page overwrites it.
    private val oldAssignment =
        "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ " +
            "('xcd?id=abc123XYZ&expires=1&ip=OLD&token=OLDtoken').substring(2).substring(1);"

    // The ideoolink variant builds get_videobid=..., which is no address.
    private val ideoolinkAssignment =
        "document.getElementById('ideoolink').innerHTML = '//streamtape.com/get_video'+ " +
            "('xcdbid=abc123XYZ&expires=1&ip=BAD&token=BADtoken').substring(3);"

    // The hidden elements hold a token that is not the real one. Reading their text gives a link that does not play.
    private val decoys =
        """
        <div id="ideoolink" style="display:none;">/streamtape.com/get_video?id=abc123XYZ&expires=1&ip=DECOY1&token=DECOYtoken1</div>
        <span id="botlink" style="display:none;">/streamtape.com/get_video?id=abc123XYZ&expires=1&ip=DECOY2&token=DECOYtoken2</span>
        <div id="robotlink" style="display:none;">/streamtape.com/get_video?id=abc123XYZ&expires=1&ip=DECOY3&token=DECOYtoken3</div>
        """.trimIndent()

    private fun page(vararg script: String) =
        """
        <html><head><title>Watch</title></head><body>
        $decoys
        <video id="mainvideo" controls></video>
        <script>
        ${script.joinToString("\n")}
        </script></body></html>
        """.trimIndent()

    @Test
    fun `the robotlink assignment is the stream and the hidden elements are not read`() {
        val found = StreamtapeResolver.parse(page(ideoolinkAssignment, realAssignment)).found().single()

        assertEquals(Found(real, "mp4"), found)
        assertTrue(found.headers.isEmpty())
    }

    @Test
    fun `when there are several robotlink assignments the last one counts`() {
        for (script in listOf(arrayOf(oldAssignment, realAssignment), arrayOf(oldAssignment, ideoolinkAssignment, realAssignment))) {
            assertEquals(
                real,
                StreamtapeResolver
                    .parse(page(*script))
                    .found()
                    .single()
                    .url,
            )
        }
    }

    @Test
    fun `a last robotlink assignment that cannot be read is a failure and an earlier one is not used`() {
        val unreadable =
            listOf(
                "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ token.substring(1);",
                "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ ('xcd?id=1').substring(2).concat('x');",
                "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ ('xcd?id=1').substring(a);",
                "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ ('xcd?id=1.substring(2);",
                "document.getElementById('robotlink').innerHTML = ;",
                "document.getElementById('robotlink').innerHTML =",
            )
        for (last in unreadable) {
            assertEquals(
                AppError.Source("Streamtape video link could not be read."),
                assertIs<Outcome.Failure>(StreamtapeResolver.parse(page(realAssignment, last))).error,
            )
        }
    }

    @Test
    fun `an address that is not get_video is not a stream`() {
        val bad =
            listOf(
                "document.getElementById('robotlink').innerHTML = '//streamtape.com/get_video'+ ('xcdbid=1&token=2').substring(3);",
                "document.getElementById('robotlink').innerHTML = 'streamtape.com/get_video?id=1';",
                "document.getElementById('robotlink').innerHTML = 'javascript:alert(1)';",
                "document.getElementById('robotlink').innerHTML = '';",
            )
        for (assignment in bad) {
            assertEquals(
                AppError.Source("Streamtape video link could not be read."),
                assertIs<Outcome.Failure>(StreamtapeResolver.parse(page(assignment))).error,
            )
        }
    }

    @Test
    fun `a page with no robotlink assignment has no video link`() {
        val pages =
            listOf(
                "",
                "<html><body>Video not found</body></html>",
                page(),
                page(ideoolinkAssignment),
                page(realAssignment.replace("'robotlink'", "'norobotlink'")),
                page(realAssignment.replace("getElementById('robotlink')", "querySelector('#robotlink')")),
            )
        for (text in pages) {
            assertEquals(
                AppError.Source("Streamtape page has no video link."),
                assertIs<Outcome.Failure>(StreamtapeResolver.parse(text)).error,
            )
        }
    }

    @Test
    fun `double quotes line breaks and a full address are read`() {
        val double =
            """document.getElementById("robotlink").innerHTML="//streamtape.to/get_video"+""" +
                """("xcd?id=1&token=T").substring(2).substring(1)"""
        val broken =
            "document.getElementById('robotlink').innerHTML =\n  '//streamtape.net/get_video'\n  + ('xcd?id=2&token=U')\n" +
                "  .substring(2)\n  .substring(1);"
        val full = "document.getElementById('robotlink').innerHTML = 'https://streamtape.com/get_video?id=3&token=V';"

        assertEquals(
            "https://streamtape.to/get_video?id=1&token=T",
            StreamtapeResolver
                .parse(page(double))
                .found()
                .single()
                .url,
        )
        assertEquals(
            "https://streamtape.net/get_video?id=2&token=U",
            StreamtapeResolver
                .parse(page(broken))
                .found()
                .single()
                .url,
        )
        assertEquals(
            "https://streamtape.com/get_video?id=3&token=V",
            StreamtapeResolver
                .parse(page(full))
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a substring drops leading characters of the string it follows in order`() {
        fun sum(source: String) = StringSum.evaluate("$source;", 0)

        assertEquals("cd", sum("'abcd'.substring(2)"))
        assertEquals("d", sum("('abcd').substring(1).substring(2)"))
        assertEquals("", sum("'ab'.substring(5)"))
        assertEquals("ab", sum("'ab'.substring(0)"))
        assertEquals("acd", sum("'a' + 'bcd'.substring(1)"))
        assertEquals("bcd", sum("('a' + 'bcd').substring(1)"))
        assertEquals("xz", sum("'x' + ('y' + ('wz').substring(1)).substring(1)"))
        assertEquals("it's", sum("'it\\'s'"))
        assertEquals("a/b", sum("\"a\\/b\""))
        assertEquals("b", sum("'a' .substring( 1 ) + 'b'"))
    }

    @Test
    fun `anything but string literals is not read`() {
        for (source in listOf(
            "name",
            "'a' + name",
            "'a' + 'b'.concat('c')",
            "'a'.substring(-1)",
            "'a'.substring(1, 2)",
            "'a'.substring()",
            "'a'.substring(99999)",
            "('a'",
            "'a",
            "'a\nb'",
            "'a' 'b'",
            "'a' + ",
            "",
        )) {
            assertNull(StringSum.evaluate("$source;", 0), source)
        }
    }

    @Test
    fun `the size of what is read is capped`() {
        val deep = "(".repeat(20) + "'x'" + ")".repeat(20)
        val many = (1..100).joinToString(" + ") { "'x'" }

        assertNull(StringSum.evaluate("$deep;", 0))
        assertNull(StringSum.evaluate("$many;", 0))
        assertEquals("x".repeat(50), StringSum.evaluate((1..50).joinToString(" + ") { "'x'" } + ";", 0))
    }

    @Test
    fun `the sum has to end the statement`() {
        assertEquals("ab", StringSum.evaluate("'a' + 'b'\ndocument.title = 'x'", 0))
        assertEquals("ab", StringSum.evaluate("'a' + 'b'</script>", 0))
        assertEquals("ab", StringSum.evaluate("'a' + 'b'", 0))
        assertNull(StringSum.evaluate("'a' + 'b' foo", 0))
    }

    @Test
    fun `it opens the streamtape hosts and their subdomains only`() {
        val resolver = StreamtapeResolver()

        assertEquals(listOf("streamtape.com", "streamtape.to", "streamtape.net", "streamtape.xyz", "streamta.pe"), StreamtapeResolver.HOSTS)
        for (host in StreamtapeResolver.HOSTS) {
            assertTrue(resolver.matches(host), host)
            assertTrue(resolver.matches("www.$host"), host)
        }
        assertFalse(resolver.matches("tapecontent.net"))
        assertFalse(resolver.matches("12345.tapecontent.net"))
        assertFalse(resolver.matches("notstreamtape.com"))
    }

    @Test
    fun `resolve fetches the page with the entry headers and returns the get_video address as an mp4`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(ideoolinkAssignment, realAssignment)) }
            val entry = embedEntry("https://streamtape.com/e/abc123XYZ", "Streamtape", mapOf("Referer" to "https://site.example/"))

            val streams = StreamtapeResolver().resolve(entry, embedHttp(client)).found()

            val request = client.requests.single()
            assertEquals("https://streamtape.com/e/abc123XYZ", request.url)
            assertEquals(mapOf("Referer" to "https://site.example/"), request.headers)
            assertEquals(real, streams.single().url)
            assertEquals("mp4", streams.single().type)
            assertEquals("Streamtape", streams.single().label)
            assertTrue(streams.single().headers.isEmpty())
            assertTrue(streams.single().subtitles.isEmpty())
        }

    @Test
    fun `a file page is read as the embed page of the same file`() {
        val name = "%5B%E2%96%BAChristmas%7EHouse%7EWars%E2%97%84%5D%7ES01E02%7EWebRip.mp4"

        assertEquals(
            "https://streamtape.com/e/AL3rM4j9jQCXV70",
            StreamtapeResolver.embedPage("https://streamtape.com/v/AL3rM4j9jQCXV70/$name"),
        )
        assertEquals("https://streamtape.to/e/a-b_C1", StreamtapeResolver.embedPage("https://streamtape.to/v/a-b_C1"))
        assertEquals("https://www.streamtape.com/e/x1", StreamtapeResolver.embedPage("https://www.streamtape.com/v/x1/file.mp4?token=1"))
        assertEquals("http://streamtape.net/e/x1", StreamtapeResolver.embedPage("http://streamtape.net/v/x1/"))
        for (kept in listOf(
            "https://streamtape.com/e/AL3rM4j9jQCXV70",
            "https://streamtape.com/e/AL3rM4j9jQCXV70/",
            "https://streamtape.com/d/AL3rM4j9jQCXV70",
            "https://streamtape.com/view/AL3rM4j9jQCXV70",
            "https://streamtape.com/v/",
            "https://streamtape.com/",
            "not an address",
        )) {
            assertEquals(kept, StreamtapeResolver.embedPage(kept))
        }
    }

    @Test
    fun `resolve asks the embed page when it is given a file page`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(ideoolinkAssignment, realAssignment)) }
            val entry = embedEntry("https://streamtape.com/v/abc123XYZ/%5BThe%7EShow%5D.mp4", "Streamtape")

            val streams = StreamtapeResolver().resolve(entry, embedHttp(client)).found()

            assertEquals("https://streamtape.com/e/abc123XYZ", client.requests.single().url)
            assertEquals(real, streams.single().url)
        }

    @Test
    fun `resolve passes a refused page on as the failure`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("", status = 404) }

            val result = StreamtapeResolver().resolve(embedEntry("https://streamtape.com/e/x"), embedHttp(client))

            assertEquals(AppError.Http(404, "Streamtape answered HTTP 404."), assertIs<Outcome.Failure>(result).error)
        }

    @Test
    fun `the page host on the source's list is enough with or without the stream's`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(ideoolinkAssignment, realAssignment)) }
            val entry = embedEntry("https://streamtape.to/e/abc123XYZ", "Streamtape")
            val hosts = arrayOf("streamtape.com", "streamtape.to", "streamtape.net", "*.tapecontent.net")
            val open = ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor(*hosts), InMemoryErrorLog())
            val shut = ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor("streamtape.to"), InMemoryErrorLog())

            val stream = assertIs<EmbedResult.Streams>(open.resolve("ext", entry)).streams.single()
            // The stream's host is the player's to name: the page's host on the list is enough.
            val unlisted = assertIs<EmbedResult.Streams>(shut.resolve("ext", entry)).streams.single()

            assertEquals(real, stream.url)
            assertEquals("Streamtape", stream.server)
            assertEquals(stream.url, unlisted.url)
        }
}
