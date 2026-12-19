package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class Mp4UploadResolverTest {
    private val file = "https://a4.mp4upload.com:183/d/xkx2ovvvz3b4quuolcsbsncelf3riciy/video.mp4"
    private val referer = mapOf("Referer" to "https://www.mp4upload.com/")

    @Test
    fun `the player source of the page is the file and the poster is not`() {
        val found = Mp4UploadResolver.parse(MP4UPLOAD_PAGE).found().single()

        assertEquals(Found(file, "mp4", referer), found)
    }

    @Test
    fun `a looser src or file string is read when the player call differs`() {
        val page =
            """<script>jwplayer("x").setup({file: "https://a1.mp4upload.com:183/d/tok/video.mp4", """ +
                """image: "https://a1.mp4upload.com/i.jpg"})</script>"""

        assertEquals(
            "https://a1.mp4upload.com:183/d/tok/video.mp4",
            Mp4UploadResolver
                .parse(page)
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a packed page is unpacked before it is read`() {
        val source = """player.src({type:"video/mp4",src:"https://a9.mp4upload.com:183/d/tok/video.mp4"});"""
        val packed = packWords(source)

        assertEquals(
            "https://a9.mp4upload.com:183/d/tok/video.mp4",
            Mp4UploadResolver
                .parse("<script>$packed</script>")
                .found()
                .single()
                .url,
        )
    }

    @Test
    fun `a page without a file fails with a sentence`() {
        for (page in listOf("", "<html>File Not Found</html>", """<script>player.src({type: "video/mp4", src: ""})</script>""")) {
            assertEquals(
                AppError.Source("mp4upload page has no video file."),
                assertIs<Outcome.Failure>(Mp4UploadResolver.parse(page)).error,
            )
        }
    }

    @Test
    fun `resolve fetches the entry page and returns an mp4 that needs the site referer`() =
        runTest {
            val client = FakeSourceHttpClient { FakeSourceHttpClient.ok(MP4UPLOAD_PAGE) }
            val entry =
                embedEntry(
                    "https://www.mp4upload.com/embed-cfdxfgf2r8hz.html",
                    "mp4upload",
                    mapOf("Referer" to "https://site.example/"),
                )

            val streams = Mp4UploadResolver().resolve(entry, embedHttp(client)).found()

            assertEquals("https://www.mp4upload.com/embed-cfdxfgf2r8hz.html", client.requests.single().url)
            assertEquals(mapOf("Referer" to "https://site.example/"), client.requests.single().headers)
            assertEquals(file, streams.single().url)
            assertEquals("mp4", streams.single().type)
            assertEquals(referer, streams.single().headers)
        }

    // A packed script with every word of the source in the dictionary, made the way the packer makes one (base 36, no collisions).
    private fun packWords(source: String): String {
        val words =
            Regex("\\w+")
                .findAll(source)
                .map { it.value }
                .distinct()
                .toList()
        require(words.size <= 36)
        val tokens = words.indices.associate { words[it] to it.toString(36) }
        require(tokens.keys.none { word -> tokens.values.contains(word) })
        val payload = Regex("\\w+").replace(source) { tokens.getValue(it.value) }.replace("'", "\\'")
        return "eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\\\b'+c.toString(a)+'\\\\b','g'),k[c]);return p}" +
            "('$payload',36,${words.size},'${words.joinToString("|")}'.split('|'),0,{}))"
    }
}
