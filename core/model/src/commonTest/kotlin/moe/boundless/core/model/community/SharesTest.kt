package moe.boundless.core.model.community

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharesTest {
    private val day = 86_400_000L

    private fun draft(
        title: String = "Solo",
        synopsis: String = "A hunter.",
        cover: String? = "https://cdn.example.com/a.jpg",
        sourceName: String = "Src",
        rating: ContentRating? = null,
    ) = ShareDraft(SeriesRef("s", "m"), sourceName, title, cover, synopsis, false, rating, 10)

    private fun share(
        expires: Long,
        opened: Long? = null,
    ): TitleShare {
        val p = Person("ann", "Ann", null, null, null)
        return TitleShare(
            "1",
            p,
            p,
            SeriesRef("s", "m"),
            "Src",
            "Solo",
            null,
            "",
            false,
            null,
            null,
            ShareLine.MustRead,
            0L,
            expires,
            opened,
        )
    }

    @Test
    fun `an unknown line key reads as must read`() {
        assertEquals(ShareLine.MustRead, ShareLine.parse("nope"))
        assertEquals(ShareLine.MustRead, ShareLine.parse(null))
        assertEquals(ShareLine.SlowBurn, ShareLine.parse("slow_burn"))
        assertEquals("slow_burn", ShareLine.SlowBurn.storedName)
    }

    @Test
    fun `every line key round trips`() {
        ShareLine.entries.forEach { assertEquals(it, ShareLine.parse(it.storedName)) }
        assertEquals(10, ShareLine.entries.size)
    }

    @Test
    fun `days left rounds up and never goes below zero`() {
        assertEquals(7, share(7 * day).daysLeft(0))
        assertEquals(1, share(day).daysLeft(day - 1))
        assertEquals(2, share(day + 1).daysLeft(0))
        assertEquals(0, share(day).daysLeft(day))
        assertEquals(0, share(day).daysLeft(5 * day))
    }

    @Test
    fun `expiry and opened follow the times`() {
        assertTrue(share(100).isExpired(100))
        assertFalse(share(100).isExpired(99))
        assertTrue(share(100, opened = 5).isOpened)
        assertFalse(share(100).isOpened)
    }

    @Test
    fun `trim cuts the title and the source name`() {
        val t = draft(title = "t".repeat(250), sourceName = "s".repeat(90)).trimmed()
        assertEquals(200, t.title.length)
        assertEquals(60, t.sourceName.length)
    }

    @Test
    fun `a short synopsis is left alone`() {
        assertEquals("A hunter.", draft().trimmed().synopsis)
    }

    @Test
    fun `a long synopsis is cut on a word with an ellipsis`() {
        val text = "word ".repeat(200)
        val cut = draft(synopsis = text).trimmed().synopsis
        assertTrue(cut.length <= 600)
        assertTrue(cut.endsWith("…"))
        assertTrue(cut.dropLast(1).endsWith("word"))
    }

    @Test
    fun `a synopsis of exactly the limit gets no ellipsis`() {
        val text = "a".repeat(600)
        assertEquals(text, draft(synopsis = text).trimmed().synopsis)
    }

    @Test
    fun `one huge word is cut hard with an ellipsis`() {
        val cut = draft(synopsis = "x".repeat(900)).trimmed().synopsis
        assertEquals(600, cut.length)
        assertTrue(cut.endsWith("…"))
    }

    @Test
    fun `a cover that is not https is dropped`() {
        assertNull(draft(cover = "http://cdn.example.com/a.jpg").trimmed().cover)
        assertNull(draft(cover = "file:///a.jpg").trimmed().cover)
        assertEquals("https://cdn.example.com/a.jpg", draft().trimmed().cover)
    }

    @Test
    fun `a restricted draft is flagged`() {
        assertTrue(draft(rating = ContentRating.Restricted).restricted)
        assertFalse(draft(rating = ContentRating.Mature).restricted)
    }

    @Test
    fun `skip reasons parse with a fallback`() {
        assertEquals(ShareSkipReason.NotAccepting, ShareSkipReason.of("not_accepting"))
        assertEquals(ShareSkipReason.Other, ShareSkipReason.of("???"))
        assertEquals(SharesFrom.Nobody, SharesFrom.of("nobody"))
        assertEquals(SharesFrom.Friends, SharesFrom.of(null))
    }

    @Test
    fun `links and addresses are stripped from the synopsis`() {
        assertEquals("Read it now.", stripLinks("Read it now. https://example.com/x?a=1"))
        assertEquals("A hunter. Enjoy!", stripLinks("A hunter. www.site.com/read Enjoy!"))
        assertEquals("Mail for news.", stripLinks("Mail bob@example.org for news."))
        assertEquals("Visit for more.", stripLinks("Visit asura.com/series for more."))
        assertEquals("Plain text, Dr. Stone and v1.5.", stripLinks("Plain text, Dr. Stone and v1.5."))
    }

    @Test
    fun `trim strips links from the synopsis`() {
        val t = draft(synopsis = "Epic. See https://spam.example/x").trimmed()
        assertEquals("Epic. See", t.synopsis)
        assertEquals("", draft(synopsis = "https://spam.example/x").trimmed().synopsis)
    }

    @Test
    fun `a cover with a port credentials or an odd host is dropped`() {
        assertNull(draft(cover = "https://cdn.example.com:8443/a.jpg").trimmed().cover)
        assertNull(draft(cover = "https://user:pw@cdn.example.com/a.jpg").trimmed().cover)
        assertNull(draft(cover = "https://localhost/a.jpg").trimmed().cover)
        assertNull(draft(cover = "https://cdn.example.com/" + "a".repeat(600)).trimmed().cover)
        assertEquals("https://cdn.example.com/a.jpg?x=1", draft(cover = "https://cdn.example.com/a.jpg?x=1").trimmed().cover)
    }

    private fun noLoneSurrogate(text: String): Boolean =
        text.indices.all { i ->
            val c = text[i]
            when {
                c.isHighSurrogate() -> i + 1 < text.length && text[i + 1].isLowSurrogate()
                c.isLowSurrogate() -> i > 0 && text[i - 1].isHighSurrogate()
                else -> true
            }
        }

    @Test
    fun `a cut never splits a surrogate pair`() {
        val smile = "\uD83D\uDE00"
        val t = draft(title = "a".repeat(199) + smile + smile, sourceName = "s".repeat(59) + smile + smile).trimmed()
        assertEquals("a".repeat(199), t.title)
        assertEquals("s".repeat(59), t.sourceName)
        val synopsis = draft(synopsis = "x".repeat(598) + smile + smile).trimmed().synopsis
        assertEquals("x".repeat(598) + "…", synopsis)
        assertTrue(noLoneSurrogate(t.title) && noLoneSurrogate(t.sourceName) && noLoneSurrogate(synopsis))
        assertEquals("a".repeat(198) + smile, draft(title = "a".repeat(198) + smile + smile).trimmed().title)
    }

    @Test
    fun `prose without a space after a full stop survives the link stripper`() {
        assertEquals("It was the end.To begin again.", stripLinks("It was the end.To begin again."))
        assertEquals("Wait.Me too.", stripLinks("Wait.Me too."))
        assertEquals("Wait.Me too. And", stripLinks("Wait.Me too. And ok.com"))
    }

    @Test
    fun `real hosts and addresses are still stripped`() {
        assertEquals("Go now.", stripLinks("Go example.com now."))
        assertEquals("Go now.", stripLinks("Go EXAMPLE.COM now."))
        assertEquals("Go now.", stripLinks("Go cdn.some-site.xyzabc/page now."))
        assertEquals("Go now.", stripLinks("Go www.anything.zzz now."))
        assertEquals("Go now.", stripLinks("Go https://a.b/c now."))
        assertEquals("Go now.", stripLinks("Go a.b@mail.example.org now."))
    }
}
