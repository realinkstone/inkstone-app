package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.VideoSubtitle
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MixDropResolverTest {
    private val file = "https://zeta-9.mxcontent.net/v2/abc123def456.mp4?s=TOKEN&e=1762400000&_t=1762382000"

    // What the page's packed script holds once unpacked: the MDCore settings, then the player code.
    private fun unpacked(
        wurl: String = "//zeta-9.mxcontent.net/v2/abc123def456.mp4?s=TOKEN&e=1762400000&_t=1762382000",
        remotesub: String = "",
        remotesublabel: String = "",
    ) = """MDCore.ref="abc123def456";MDCore.vserver="vs12";MDCore.wurl="$wurl";MDCore.remotesub="$remotesub";""" +
        """MDCore.remotesublabel="$remotesublabel";MDCore.poster="//i-9.mxcontent.net/p/abc123def456.jpg";""" +
        """var player=jwplayer("vp");player.setup({file:MDCore.wurl,image:MDCore.poster});"""

    private fun page(script: String) =
        """<html><head><title>MixDrop</title></head><body><div id="vp"></div><script src="/js/jwplayer.js"></script>""" +
            """<script type="text/javascript">$script</script></body></html>"""

    @Test
    fun `the unpacked wurl is the mp4 and the stream carries the phone agent and nothing else`() {
        val found = MixDropResolver.parse(page(pack(unpacked()))).found().single()

        assertEquals(Found(file, "mp4", mapOf("User-Agent" to PHONE_SAFARI_AGENT)), found)
        assertEquals(setOf("User-Agent"), found.headers.keys)
    }

    @Test
    fun `the phone agent is the one the Apple loader sends`() {
        assertEquals(
            "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) " +
                "Version/17.0 Mobile/15E148 Safari/604.1",
            PHONE_SAFARI_AGENT,
        )
        assertEquals(mapOf("User-Agent" to PHONE_SAFARI_AGENT), MixDropResolver.STREAM_HEADERS)
    }

    @Test
    fun `a remote subtitle becomes a subtitle with its label and format`() {
        val script = unpacked(remotesub = "//s.mxcontent.net/sub/abc123def456.vtt", remotesublabel = "English")

        val found = MixDropResolver.parse(page(pack(script))).found().single()

        assertEquals(listOf(VideoSubtitle("https://s.mxcontent.net/sub/abc123def456.vtt", "English", "", "vtt")), found.subtitles)
    }

    @Test
    fun `a subtitle with no label is called Subtitles and an empty one is none`() {
        val unlabelled = unpacked(remotesub = "https://s.example/sub.srt")
        val empty = unpacked(remotesub = "")
        val notAddress = unpacked(remotesub = "javascript:alert(1)", remotesublabel = "Bad")

        assertEquals(
            listOf(VideoSubtitle("https://s.example/sub.srt", "Subtitles", "", "srt")),
            MixDropResolver
                .parse(page(pack(unlabelled)))
                .found()
                .single()
                .subtitles,
        )
        assertEquals(
            emptyList(),
            MixDropResolver
                .parse(page(pack(empty)))
                .found()
                .single()
                .subtitles,
        )
        assertEquals(
            emptyList(),
            MixDropResolver
                .parse(page(pack(notAddress)))
                .found()
                .single()
                .subtitles,
        )
    }

    @Test
    fun `a script that is not packed is read too and escaped slashes are undone`() {
        val plain = """MDCore.wurl="\/\/zeta-9.mxcontent.net\/v2\/abc.mp4?s=T&e=1&_t=2";MDCore.remotesub="";"""

        assertEquals(
            "https://zeta-9.mxcontent.net/v2/abc.mp4?s=T&e=1&_t=2",
            MixDropResolver
                .parse(page(plain))
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `the first script that sets wurl wins and a key set twice keeps its last value`() {
        val ad = pack("""var ad={url:"https://ads.example/x"};ad.start();""")
        val twice = """MDCore.wurl="//old.mxcontent.net/v2/a.mp4";MDCore.wurl="//zeta-9.mxcontent.net/v2/b.mp4?s=T";"""

        assertEquals(
            file,
            MixDropResolver
                .parse(page(ad + pack(unpacked()) + pack(twice)))
                .found()
                .single()
                .url,
        )
        assertEquals(
            "https://zeta-9.mxcontent.net/v2/b.mp4?s=T",
            MixDropResolver
                .parse(page(pack(twice)))
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a page without a usable wurl has no video file`() {
        val pages =
            listOf(
                "",
                "<html><body>Video not found</body></html>",
                page(pack("""var player=1;""")),
                page(pack(unpacked(wurl = ""))),
                page(pack(unpacked(wurl = "javascript:alert(1)"))),
                page(pack(unpacked(wurl = "/v2/relative.mp4"))),
                page("""MDCore.wurl="//zeta-9.mxcontent.net/v2/a.mp4?s=T"""),
                page("""MDCore.wurl="//zeta-9.mxcontent.net/v2/a.mp4?s=T""" + "\n" + """var x="y";"""),
                page("""MDCore.remotesub="//s.example/a.vtt";"""),
            )
        for (text in pages) {
            assertEquals(AppError.Source("MixDrop page has no video file."), assertIs<Outcome.Failure>(MixDropResolver.parse(text)).error)
        }
    }

    @Test
    fun `it opens the mixdrop and mxdrop hosts and their subdomains only`() {
        val resolver = MixDropResolver()
        val hosts =
            listOf(
                "mixdrop.top",
                "mixdrop.ag",
                "mixdrop.to",
                "mixdrop.co",
                "mixdrop.ps",
                "mixdrop.si",
                "mixdrop.bz",
                "mixdrop.ch",
                "mixdrop.cv",
                "mxdrop.click",
            )

        assertEquals(hosts, MixDropResolver.HOSTS)
        for (host in hosts) {
            assertTrue(resolver.matches(host), host)
            assertTrue(resolver.matches("www.$host"), host)
        }
        assertFalse(resolver.matches("mxcontent.net"))
        assertFalse(resolver.matches("zeta-9.mxcontent.net"))
        assertFalse(resolver.matches("mixdrop.xyz"))
        assertFalse(resolver.matches("notmixdrop.top"))
    }

    @Test
    fun `resolve sends the entry headers to the page but never to the stream`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(pack(unpacked()))) }
            val referer = mapOf("Referer" to "https://site.example/episode-1", "Origin" to "https://site.example", "Cookie" to "a=b")
            val entry = embedEntry("https://mixdrop.top/e/abc123def456", "MixDrop", referer)

            val streams = MixDropResolver().resolve(entry, embedHttp(client)).found()

            val request = client.requests.single()
            assertEquals("https://mixdrop.top/e/abc123def456", request.url)
            assertEquals(referer + ("User-Agent" to PHONE_SAFARI_AGENT), request.headers)
            assertEquals(file, streams.single().url)
            assertEquals("mp4", streams.single().type)
            assertEquals("MixDrop", streams.single().label)
            assertEquals(mapOf("User-Agent" to PHONE_SAFARI_AGENT), streams.single().headers)
        }

    // The page signs the file's address for the agent that read it, so the two must be one.
    @Test
    fun `the page is read with the agent the stream is asked with whatever agent the entry names`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(pack(unpacked()))) }
            val entry =
                embedEntry(
                    "https://mixdrop.top/e/abc123def456",
                    "MixDrop",
                    mapOf(
                        "user-agent" to "Firefox",
                        "Referer" to "https://site.example/",
                    ),
                )

            val stream = MixDropResolver().resolve(entry, embedHttp(client)).found().single()

            val sent = client.requests.single().headers
            assertEquals(mapOf("Referer" to "https://site.example/", "User-Agent" to PHONE_SAFARI_AGENT), sent)
            assertEquals(sent["User-Agent"], stream.headers["User-Agent"])
        }

    @Test
    fun `resolve passes a refused page on as the failure`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok("", status = 403) }

            val result = MixDropResolver().resolve(embedEntry("https://mxdrop.click/e/x"), embedHttp(client))

            assertEquals(AppError.Http(403, "MixDrop answered HTTP 403."), assertIs<Outcome.Failure>(result).error)
        }

    @Test
    fun `the page host on the source's list is enough with or without the stream's`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(page(pack(unpacked()))) }
            val entry = embedEntry("https://mixdrop.ag/e/abc123def456", "MixDrop", mapOf("Referer" to "https://site.example/"))
            val open =
                ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor("mixdrop.ag", "*.mxcontent.net"), InMemoryErrorLog())
            val shut = ResolvingEmbedStreams(EmbedResolvers.standard(), client, policyFor("mixdrop.ag"), InMemoryErrorLog())

            val stream = assertIs<EmbedResult.Streams>(open.resolve("ext", entry)).streams.single()
            // The stream's host is the player's to name: the page's host on the list is enough.
            val unlisted = assertIs<EmbedResult.Streams>(shut.resolve("ext", entry)).streams.single()

            assertEquals(file, stream.url)
            assertEquals("MixDrop", stream.server)
            assertEquals(mapOf("User-Agent" to PHONE_SAFARI_AGENT), stream.headers)
            assertEquals(stream.url, unlisted.url)
        }

    // A P.A.C.K.E.R script in the form the page uses: every word of [source] is a dictionary entry of a base 62 token.
    private fun pack(source: String): String {
        val words =
            Regex("\\w+")
                .findAll(source)
                .map { it.value }
                .distinct()
                .toList()
        val tokens = words.indices.associate { words[it] to Packer.token(it, BASE) }
        val payload =
            Regex("\\w+").replace(source) { tokens.getValue(it.value) }.replace("\\", "\\\\").replace("'", "\\'")
        return "eval(function(p,a,c,k,e,d){" +
            "e=function(c){return(c<a?'':e(parseInt(c/a)))+((c=c%a)>35?String.fromCharCode(c+29):c.toString(36))};" +
            "if(!''.replace(/^/,String)){while(c--){d[e(c)]=k[c]||e(c)}k=[function(e){return d[e]}];e=function(){return'\\\\w+'};c=1};" +
            "while(c--){if(k[c]){p=p.replace(new RegExp('\\\\b'+e(c)+'\\\\b','g'),k[c])}}return p}" +
            "('$payload',$BASE,${words.size},'${words.joinToString("|")}'.split('|'),0,{}))"
    }

    private companion object {
        const val BASE = 62
    }
}
