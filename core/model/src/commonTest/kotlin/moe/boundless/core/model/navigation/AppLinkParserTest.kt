package moe.boundless.core.model.navigation

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The cases of the Flutter `deep_link_handler_test` and the shapes `deep_link_handler.dart` documents, over the parser. */
class AppLinkParserTest {
    private fun parse(link: String): AppLink = AppLinkParser.parse(link)

    @Test
    fun `tab links name their tab`() {
        assertEquals(AppLink.OpenTab(AppTab.Library), parse("boundless://library"))
        assertEquals(AppLink.OpenTab(AppTab.Browse), parse("boundless://browse"))
        assertEquals(AppLink.OpenTab(AppTab.Search), parse("boundless://search"))
        assertEquals(AppLink.OpenTab(AppTab.History), parse("boundless://history"))
    }

    @Test
    fun `a search link carries the title to look up`() {
        assertEquals(AppLink.Search("Solo Leveling"), parse("boundless://search?q=Solo%20Leveling"))
        assertEquals(AppLink.OpenTab(AppTab.Search), parse("boundless://search?q="))
    }

    @Test
    fun `a tab link ignores case in the scheme and the host`() {
        assertEquals(AppLink.OpenTab(AppTab.History), parse("BOUNDLESS://History"))
    }

    @Test
    fun `screen links open the pages of Settings`() {
        assertEquals(AppLink.OpenPage(LinkPage.RecentUpdates), parse("boundless://updates"))
        assertEquals(AppLink.OpenPage(LinkPage.Downloads), parse("boundless://downloads"))
        assertEquals(AppLink.OpenPage(LinkPage.Statistics), parse("boundless://stats"))
    }

    @Test
    fun `the profile link is the readers own`() {
        assertEquals(AppLink.Profile(username = null), parse("boundless://profile"))
    }

    @Test
    fun `the friends link opens the friends segment`() {
        assertEquals(AppLink.OpenFriends, parse("boundless://friends"))
        assertEquals(AppLink.OpenFriends, parse("BOUNDLESS://Friends"))
    }

    @Test
    fun `the continue link resumes reading`() {
        assertEquals(AppLink.ContinueReading, parse("boundless://continue"))
    }

    @Test
    fun `a series link carries both ids in the query`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("asura", "solo-leveling")), parse("boundless://series?ext=asura&manga=solo-leveling"))
    }

    @Test
    fun `a series link reads its ids in either order and decodes them`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("my source", "a/b")), parse("boundless://series?manga=a%2Fb&ext=my+source"))
    }

    @Test
    fun `a series link with a repeated name keeps the last value`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("two", "m")), parse("boundless://series?ext=one&ext=two&manga=m"))
    }

    @Test
    fun `a series link ignores a fragment`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("a", "b")), parse("boundless://series?ext=a&manga=b#top"))
    }

    @Test
    fun `the old manga link carries the ids as path segments`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("asura", "solo")), parse("boundless://manga/asura/solo"))
    }

    @Test
    fun `an old manga link with an escaped segment decodes it`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("asura", "café 1")), parse("boundless://manga/asura/caf%C3%A9%201"))
    }

    @Test
    fun `an old manga link may carry more segments and a trailing slash`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("a", "b")), parse("boundless://manga/a/b/extra"))
        assertEquals(AppLink.OpenSeries(SeriesRef("a", "b")), parse("boundless://manga/a/b/"))
    }

    @Test
    fun `the add repository link fills the address`() {
        assertEquals(
            AppLink.AddRepository("https://repo.example/index.json"),
            parse("boundless://addrepo?url=https%3A%2F%2Frepo.example%2Findex.json"),
        )
    }

    @Test
    fun `the hyphenated add repository link is the same link`() {
        assertEquals(
            AppLink.AddRepository("https://repo.example/index.json"),
            parse("boundless://add-repo?url=https%3A%2F%2Frepo.example%2Findex.json"),
        )
    }

    @Test
    fun `an unescaped address in the query is read as it is`() {
        assertEquals(
            AppLink.AddRepository("https://boundless.moe/repo"),
            parse("boundless://addrepo?url=https://boundless.moe/repo"),
        )
    }

    @Test
    fun `a tracker return carries its parameters`() {
        assertEquals(
            AppLink.TrackerCallback(tracker = "anilist", code = "abc", error = null, state = "s1", issuer = null),
            parse("boundless://auth/anilist?code=abc&state=s1"),
        )
        assertEquals(
            AppLink.TrackerCallback(tracker = "mal", code = null, error = "access_denied", state = null, issuer = null),
            parse("boundless://auth/mal?error=access_denied"),
        )
        assertEquals(
            AppLink.TrackerCallback(tracker = "mangabaka", code = "c", error = null, state = "s", issuer = "https://id.example"),
            parse("boundless://auth/mangabaka?code=c&state=s&iss=https%3A%2F%2Fid.example"),
        )
    }

    @Test
    fun `every tracker the Flutter app knows is accepted`() {
        for (tracker in listOf("anilist", "mal", "kitsu", "shikimori", "bangumi", "mangaupdates", "mangabaka")) {
            assertIs<AppLink.TrackerCallback>(parse("boundless://auth/$tracker?code=x"))
        }
    }

    @Test
    fun `a public profile on the website opens that profile`() {
        assertEquals(AppLink.Profile("some name"), parse("https://boundless.moe/u/some%20name"))
        assertEquals(AppLink.Profile("reader"), parse("https://www.boundless.moe/u/reader/"))
    }

    @Test
    fun `a comment thread on the website opens that thread`() {
        assertEquals(AppLink.CommentThread("t-123"), parse("https://boundless.moe/series/t-123"))
    }

    @Test
    fun `the image of a profile card is not a profile link`() {
        assertIs<AppLink.Ignored>(parse("https://boundless.moe/u/reader/card.png"))
    }

    @Test
    fun `a website path the association files do not list is ignored`() {
        assertIs<AppLink.Ignored>(parse("https://boundless.moe/"))
        assertIs<AppLink.Ignored>(parse("https://boundless.moe/u"))
        assertIs<AppLink.Ignored>(parse("https://boundless.moe/blog/post"))
        assertIs<AppLink.Ignored>(parse("http://boundless.moe/u/reader"))
    }

    @Test
    fun `links that are ignored are handed back as received`() {
        val ignored =
            listOf(
                "boundless://nothing",
                "boundless://",
                "boundless://library2",
                "boundless://series",
                "boundless://series?ext=only",
                "boundless://series?manga=only",
                "boundless://manga/onlyone",
                "boundless://manga",
                "boundless://addrepo",
                "boundless://auth",
                "boundless://auth/unknowntracker?code=x",
                "https://example.com/library",
                "other://library",
                "boundless:library",
                "library",
                "",
            )

        for (link in ignored) {
            val parsed = parse(link)
            assertEquals(AppLink.Ignored(link), parsed, link)
        }
    }

    @Test
    fun `a blank id is not a link to a title`() {
        assertIs<AppLink.Ignored>(parse("boundless://series?ext=&manga=b"))
        assertIs<AppLink.Ignored>(parse("boundless://series?ext=a&manga=%20"))
        assertIs<AppLink.Ignored>(parse("boundless://manga//b"))
        assertIs<AppLink.Ignored>(parse("boundless://addrepo?url="))
    }

    @Test
    fun `the log message names the link in the words of the Flutter app`() {
        assertEquals("Ignored an unrecognized boundless:// link: boundless://nothing", AppLink.Ignored("boundless://nothing").logMessage)
    }

    @Test
    fun `surrounding spaces do not matter`() {
        assertEquals(AppLink.OpenTab(AppTab.Browse), parse("  boundless://browse \n"))
    }

    @Test
    fun `a percent sign that is not an escape stays as it is`() {
        assertEquals(AppLink.OpenSeries(SeriesRef("a", "100%")), parse("boundless://series?ext=a&manga=100%"))
        assertEquals(AppLink.OpenSeries(SeriesRef("a", "5%zz")), parse("boundless://series?ext=a&manga=5%zz"))
    }

    @Test
    fun `a host with a port or credentials is read by its host`() {
        assertEquals(AppLink.OpenTab(AppTab.Library), parse("boundless://user@library:80"))
    }

    @Test
    fun `a damaged link is ignored and never throws`() {
        listOf("::::", "boundless://%%%", "boundless://series?%=%&=", "://x").forEach { link ->
            assertEquals(AppLink.Ignored(link), parse(link), link)
        }
    }

    @Test
    fun `the continue link accepts a path it does not use`() {
        assertEquals(AppLink.ContinueReading, parse("boundless://continue/anything?x=1"))
    }

    @Test
    fun `the inkstone scheme reads the same links`() {
        assertEquals(
            AppLink.AddRepository("https://inkstone.web.app"),
            parse("inkstone://addrepo?url=https%3A%2F%2Finkstone.web.app"),
        )
        assertEquals(AppLink.ContinueReading, parse("inkstone://continue"))
    }
}
