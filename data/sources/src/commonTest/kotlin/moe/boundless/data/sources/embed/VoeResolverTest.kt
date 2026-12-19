package moe.boundless.data.sources.embed

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.fakes.FakeSourceHttpClient
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// The page's encoding run forwards on a made up player data: base64, three on, reversed, base64, three noise markers, ROT13.
private const val PAYLOAD =
    "CR1fI0y3Z1@\$qLARqaZyEU^^Map4sSkfFG#&ICZ0EoMKyLpTImM3OyomkTM284pR91GGMyAyIoKKt0Iy15KKSCr2coG29IAJI4ASMbsSyjM3A7Jy1hCUkCBIOYMw" +
        "AIF2Efpz1Zqx1oM2yEAzMiHGIpnmkWM21MpTMmIKOZqxkJHQkDpH1FJGAJH1IMHmZ8E1V0HIqyrRkoKGAEJ1k3CUkpoRx1G3gRsH98HRgypwkJKKuiAI14JGICZ1" +
        "yjMKu2pTM5M0gaomunG288pTq4FRqbq1uXKKx4Jx84GIgqAJ9XMJ9IAH95pa1zryIYM3WAoSWfJQIpsSx2MK1AsTt="

private const val MASTER = "https://delivery-node-x1.voe-network.net/engine/hls2/01/abc/master.m3u8?t=TOKEN&s=1"

private fun voePage(payload: String = PAYLOAD) = """<html><script type="application/json">["$payload"]</script></html>"""

class VoeResolverTest {
    @Test
    fun `the encoded player data gives the HLS master`() {
        val found = VoeResolver.parse(voePage(), "https://voe.sx/")

        assertEquals(Found(MASTER, "hls", mapOf("Referer" to "https://voe.sx/")), found)
    }

    @Test
    fun `a redirect page is followed once to the mirror with VOE as the Referer`() =
        runTest {
            val client =
                FakeSourceHttpClient { request ->
                    if (request.url == "https://voe.sx/e/xyz") {
                        FakeSourceHttpClient.ok("""<script>window.location.href = 'https://mirror-abc.example/e/xyz';</script>""")
                    } else {
                        FakeSourceHttpClient.ok(voePage())
                    }
                }

            val stream = VoeResolver().resolve(embedEntry("https://voe.sx/e/xyz", "VOE"), embedHttp(client)).found().single()

            assertEquals(MASTER, stream.url)
            assertEquals("https://mirror-abc.example/e/xyz", client.requests[1].url)
            assertEquals(mapOf("Referer" to "https://voe.sx/"), client.requests[1].headers)
        }

    @Test
    fun `an older page with a plain or base64 hls is read`() {
        val plain = """<script>var sources = {'hls': 'https://cdn.example/hls/m.m3u8?t=1', 'video_height': 720};</script>"""
        val coded = """<script>var sources = {'hls': 'aHR0cHM6Ly9jZG4uZXhhbXBsZS9obHMvbS5tM3U4P3Q9Mg==', 'video_height': 720};</script>"""

        assertEquals("https://cdn.example/hls/m.m3u8?t=1", VoeResolver.parse(plain, "https://voe.sx/")?.url)
        assertEquals("https://cdn.example/hls/m.m3u8?t=2", VoeResolver.parse(coded, "https://voe.sx/")?.url)
    }

    @Test
    fun `a payload that does not decode gives nothing`() {
        assertNull(VoeResolver.decode("not a payload"))
        assertNull(VoeResolver.parse(voePage("not a payload"), "https://voe.sx/"))
    }
}
