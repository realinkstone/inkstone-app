package moe.boundless.data.sources.embed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class EmbedResolversTest {
    private val resolvers = EmbedResolvers.standard()

    @Test
    fun `the supported hosts are the domains the resolvers open`() {
        assertEquals(
            listOf(
                "dailymotion.com",
                "dai.ly",
                "rumble.com",
                "ok.ru",
                "mp4upload.com",
                "morencius.com",
                "vidhide.com",
                "earnvids.com",
                "vidmoly.org",
                "vidmoly.biz",
                "vidmoly.net",
                "streamtape.com",
                "streamtape.to",
                "streamtape.net",
                "streamtape.xyz",
                "streamta.pe",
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
                "filemoon.sx",
                "filemoon.to",
                "filemoon.in",
                "filemoon.nl",
                "filemoon.wf",
                "filemoon.lat",
                "streamwish.com",
                "streamwish.to",
                "streamwish.site",
                "playerwish.com",
                "wishonly.site",
                "swhoi.com",
                "swdyu.com",
                "strwish.com",
                "wishembed.pro",
                "embedwish.com",
                "voe.sx",
                "dood.la",
                "dood.li",
                "dood.pm",
                "dood.re",
                "dood.so",
                "dood.to",
                "dood.watch",
                "dood.ws",
                "dood.wf",
                "dood.yt",
                "dood.cx",
                "doodstream.com",
                "ds2play.com",
                "ds2video.com",
                "d000d.com",
                "d0000d.com",
                "dooood.com",
                "playmogo.com",
            ),
            EmbedResolvers.supportedHosts,
        )
    }

    @Test
    fun `every supported host and a subdomain of it has a resolver`() {
        for (host in EmbedResolvers.supportedHosts) {
            assertIs<EmbedResolver>(resolvers.forHost(host), host)
            assertIs<EmbedResolver>(resolvers.forHost("www.$host"), host)
        }
    }

    @Test
    fun `each host goes to its own resolver`() {
        assertIs<DailymotionResolver>(resolvers.forHost("geo.dailymotion.com"))
        assertIs<DailymotionResolver>(resolvers.forHost("dai.ly"))
        assertIs<RumbleResolver>(resolvers.forHost("rumble.com"))
        assertIs<OkRuResolver>(resolvers.forHost("m.ok.ru"))
        assertIs<Mp4UploadResolver>(resolvers.forHost("www.mp4upload.com"))
        assertIs<FilemoonResolver>(resolvers.forHost("filemoon.sx"))
        assertIs<StreamWishResolver>(resolvers.forHost("swdyu.com"))
        assertIs<VoeResolver>(resolvers.forHost("voe.sx"))
        assertIs<DoodResolver>(resolvers.forHost("d0000d.com"))
        assertIs<VidHideResolver>(resolvers.forHost("morencius.com"))
        // Byse opens nothing: its resolver is there to say why at once, so its hosts are not in supportedHosts.
        assertIs<ByseResolver>(resolvers.forHost("bysekoze.com"))
    }

    @Test
    fun `each new host goes to its own resolver`() {
        for (host in VidmolyResolver.HOSTS) assertIs<VidmolyResolver>(resolvers.forHost(host), host)
        for (host in StreamtapeResolver.HOSTS) assertIs<StreamtapeResolver>(resolvers.forHost(host), host)
        for (host in MixDropResolver.HOSTS) assertIs<MixDropResolver>(resolvers.forHost(host), host)
        assertIs<VidmolyResolver>(resolvers.forHost("www.vidmoly.org"))
        assertIs<StreamtapeResolver>(resolvers.forHost("www.streamtape.to"))
        assertIs<MixDropResolver>(resolvers.forHost("mxdrop.click"))
    }

    @Test
    fun `a host that merely ends like a supported one has none`() {
        assertNull(resolvers.forHost("notrumble.com"))
        assertNull(resolvers.forHost("rumble.com.evil.example"))
        assertNull(resolvers.forHost("ok.ru.example"))
        assertNull(resolvers.forHost("bysekoze.com.evil.example"))
        assertNull(resolvers.forHost("vidmoly.me"))
        assertNull(resolvers.forHost("vidmoly.to"))
        assertNull(resolvers.forHost("streamtape.com.evil.example"))
        assertNull(resolvers.forHost("notstreamtape.com"))
        assertNull(resolvers.forHost("12345.tapecontent.net"))
        assertNull(resolvers.forHost("mixdrop.xyz"))
        assertNull(resolvers.forHost("zeta-9.mxcontent.net"))
        assertNull(resolvers.forHost(""))
    }

    @Test
    fun `resolvers are named for the log and the server label`() {
        assertEquals(
            listOf("Dailymotion", "Rumble", "OK.ru", "mp4upload", "VidHide", "Vidmoly", "Streamtape", "MixDrop"),
            listOf(
                DailymotionResolver(),
                RumbleResolver(),
                OkRuResolver(),
                Mp4UploadResolver(),
                VidHideResolver(),
                VidmolyResolver(),
                StreamtapeResolver(),
                MixDropResolver(),
            ).map { it.name },
        )
    }
}
