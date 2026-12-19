package moe.boundless.core.model.presence

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiscordActivityTest {
    private val series = SeriesRef("asura scans", "solo/leveling?")

    @Test
    fun `a tab shows its words the app icon and the download button`() {
        val card = DiscordActivities.screen(DiscordAppScreen.Library)

        assertEquals("In the Library", card.details)
        assertEquals("", card.state)
        assertEquals(DiscordActivities.APP_ICON_URL, card.largeImage)
        assertEquals("Boundless", card.largeText)
        assertNull(card.smallImage)
        assertNull(card.startedAtEpochSeconds)
        assertEquals(listOf(DiscordButton("Download Boundless", DiscordActivities.DOWNLOAD_URL)), card.buttons)
    }

    @Test
    fun `every tab has its own words`() {
        val words = DiscordAppScreen.entries.map { it.details to it.state }
        assertEquals(words.size, words.toSet().size)
        assertEquals("Searching" to "", DiscordAppScreen.Search.details to DiscordAppScreen.Search.state)
        assertEquals("In Settings" to "", DiscordAppScreen.Settings.details to DiscordAppScreen.Settings.state)
    }

    @Test
    fun `a title with a vetted cover shows the cover large and the icon small`() {
        val card =
            DiscordActivities.reading(
                series,
                "Solo Leveling",
                "Chapter 179",
                "Asura Scans",
                "https://cdn.example/c.jpg",
                1_700_000_000L,
            )

        assertEquals("Reading Solo Leveling", card.details)
        assertEquals("Chapter 179", card.state)
        assertEquals("https://cdn.example/c.jpg", card.largeImage)
        assertEquals("Solo Leveling", card.largeText)
        assertEquals(DiscordActivities.APP_ICON_URL, card.smallImage)
        assertEquals("Boundless via Asura Scans", card.smallText)
        assertEquals(1_700_000_000L, card.startedAtEpochSeconds)
    }

    @Test
    fun `a title with no usable cover shows the app icon large and nothing small`() {
        val card = DiscordActivities.reading(series, "T", "Chapter 1", "S", null, null)

        assertEquals(DiscordActivities.APP_ICON_URL, card.largeImage)
        assertNull(card.smallImage)
        assertNull(card.startedAtEpochSeconds)
    }

    @Test
    fun `the first button opens the title through the app link encoded`() {
        val card = DiscordActivities.reading(series, "T", "C", "S", null, null)

        assertEquals("Read on Boundless", card.buttons[0].label)
        assertEquals("boundless://series?ext=asura%20scans&manga=solo%2Fleveling%3F", card.buttons[0].url)
        assertEquals("Download Boundless", card.buttons[1].label)
        assertEquals(2, card.buttons.size)
    }

    @Test
    fun `the link carries non ascii ids as utf8 percent bytes`() {
        assertEquals("boundless://series?ext=a&manga=%E3%81%82", DiscordActivities.seriesLink(SeriesRef("a", "あ")))
    }

    @Test
    fun `a line past 128 characters is cut with an ellipsis`() {
        val long = "x".repeat(300)
        val card = DiscordActivities.reading(series, long, long, "S", null, null)

        assertEquals(128, card.details.length)
        assertTrue(card.details.endsWith("…"))
        assertEquals(128, card.state.length)
        assertEquals(128, card.largeText?.length)
    }
}

class DiscordCoversTest {
    @Test
    fun `a public https address stays as it is`() {
        assertEquals("https://cdn.example/a/b.jpg?x=1", DiscordCovers.normalize("  https://cdn.example/a/b.jpg?x=1 "))
    }

    @Test
    fun `plain http and protocol relative addresses are upgraded`() {
        assertEquals("https://cdn.example/a.jpg", DiscordCovers.normalize("http://cdn.example/a.jpg"))
        assertEquals("https://cdn.example/a.jpg", DiscordCovers.normalize("//cdn.example/a.jpg"))
    }

    @Test
    fun `missing relative and other scheme addresses are no cover`() {
        for (raw in listOf(
            null,
            "",
            "   ",
            "/covers/a.jpg",
            "covers/a.jpg",
            "file:///a.jpg",
            "data:image/png;base64,AA",
            "ftp://x.example/a.jpg",
        )) {
            assertNull(DiscordCovers.normalize(raw), raw)
        }
    }

    @Test
    fun `an over long address is no cover`() {
        assertNull(DiscordCovers.normalize("https://cdn.example/" + "a".repeat(260)))
        assertEquals(256, DiscordCovers.normalize("https://cdn.example/" + "a".repeat(236))?.length)
    }

    @Test
    fun `local and private hosts are no cover`() {
        val hosts =
            listOf(
                "localhost",
                "printer.local",
                "db.internal",
                "intranet",
                "127.0.0.1",
                "10.1.2.3",
                "172.16.0.1",
                "172.31.255.255",
                "192.168.1.5",
                "169.254.1.1",
                "0.0.0.0",
                "[::1]",
                "[fe80::1]",
                "[fd12:3456::1]",
            )
        for (host in hosts) assertNull(DiscordCovers.normalize("https://$host/a.jpg"), host)
    }

    @Test
    fun `public hosts next to the private ranges are covers`() {
        for (host in listOf("172.32.0.1", "172.15.0.1", "192.169.1.1", "11.0.0.1", "8.8.8.8", "cdn.example.com", "a.b.c.example")) {
            assertEquals("https://$host/a.jpg", DiscordCovers.normalize("https://$host/a.jpg"), host)
        }
    }

    @Test
    fun `a port and user info do not hide a private host`() {
        assertNull(DiscordCovers.normalize("https://user:pw@192.168.1.5:8080/a.jpg"))
        assertEquals("https://cdn.example:8443/a.jpg", DiscordCovers.normalize("https://cdn.example:8443/a.jpg"))
    }

    @Test
    fun `a query that mentions localhost does not make the host local`() {
        assertEquals("https://cdn.example/a.jpg?u=localhost", DiscordCovers.normalize("https://cdn.example/a.jpg?u=localhost"))
    }

    @Test
    fun `the image types Discord shows`() {
        assertTrue("image/webp" in DiscordCovers.okTypes)
        assertTrue("text/html" !in DiscordCovers.okTypes)
    }

    @Test
    fun `the chapter line names the page only when it is known and in range`() {
        assertEquals("Chapter 3 · Page 5 of 20", DiscordActivities.pageLine("Chapter 3", 5, 20))
        assertEquals("Chapter 3", DiscordActivities.pageLine("Chapter 3", null, 20))
        assertEquals("Chapter 3", DiscordActivities.pageLine("Chapter 3", 21, 20))
        assertEquals("Chapter 3", DiscordActivities.pageLine("Chapter 3", 1, 0))
    }

    @Test
    fun `an accent picks its own icon and anything else shows the default`() {
        assertTrue(DiscordActivities.iconUrl("mint").endsWith("/icon-mint.png?v=2"))
        // Stored ids that were renamed find the renamed file.
        assertTrue(DiscordActivities.iconUrl("void").endsWith("/icon-bone.png?v=2"))
        assertTrue(DiscordActivities.iconUrl("monochrome").endsWith("/icon-mono.png?v=2"))
        assertTrue(DiscordActivities.iconUrl("cosmicOrange").endsWith("/icon-nova.png?v=2"))
        assertTrue(DiscordActivities.iconUrl("ink").endsWith("/icon-ink.png?v=2"))
        assertEquals(DiscordActivities.APP_ICON_URL, DiscordActivities.iconUrl("boundless"))
        assertEquals(DiscordActivities.APP_ICON_URL, DiscordActivities.iconUrl("wallpaper"))
        assertEquals(DiscordActivities.APP_ICON_URL, DiscordActivities.iconUrl(null))
        assertEquals(
            DiscordActivities.iconUrl("ember"),
            DiscordActivities.screen(DiscordAppScreen.Library, DiscordActivities.iconUrl("ember")).largeImage,
        )
    }
}
