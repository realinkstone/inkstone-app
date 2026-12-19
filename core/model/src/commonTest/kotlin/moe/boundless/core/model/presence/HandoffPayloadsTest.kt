package moe.boundless.core.model.presence

import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.ReadingSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandoffPayloadsTest {
    private fun session(
        title: String = "Solo Leveling",
        source: String = "Asura Scans",
        sourceId: String = "asura",
        mangaId: String = "solo",
        chapterId: String = "c179",
        progress: Double = 0.1234567,
        isNovel: Boolean = false,
    ) = ReadingSession(
        series = SeriesRef(sourceId, mangaId),
        chapterId = chapterId,
        sourceLabel = source,
        title = title,
        chapterLabel = "Chapter 179",
        chapterIndex = 178,
        chapterNumber = 179.0,
        progressFraction = progress,
        isNovel = isNovel,
        coverUrl = null,
        sourceAlwaysIncognito = false,
    )

    @Test
    fun `a session becomes a flat payload with progress to the thousandth`() {
        val payload = assertNotNull(HandoffPayloads.of(session()))

        assertEquals(HandoffPayload("asura", "solo", "c179", 178, 0.123, "Solo Leveling", "Asura Scans", false), payload)
    }

    @Test
    fun `a chapter without an id and a local file are not offered`() {
        assertNull(HandoffPayloads.of(session(chapterId = "")))
        assertNull(HandoffPayloads.of(session(sourceId = HandoffPayloads.LOCAL_SOURCE_ID)))
    }

    @Test
    fun `progress is kept between zero and one and a number that is not one reads zero`() {
        assertEquals(1.0, HandoffPayloads.of(session(progress = 7.0))?.progress)
        assertEquals(0.0, HandoffPayloads.of(session(progress = -1.0))?.progress)
        assertEquals(0.0, HandoffPayloads.of(session(progress = Double.NaN))?.progress)
        assertEquals(0.0, HandoffPayloads.of(session(progress = Double.POSITIVE_INFINITY))?.progress)
    }

    @Test
    fun `a long title and source name are cut to 48 and 24 characters`() {
        val payload = assertNotNull(HandoffPayloads.of(session(title = "t".repeat(100), source = "s".repeat(100))))

        assertEquals(48, payload.title?.length)
        assertEquals(24, payload.sourceLabel?.length)
    }

    @Test
    fun `a cut never ends in a space or splits an emoji`() {
        val spaced = HandoffPayloads.of(session(title = "a".repeat(47) + " b"))
        assertEquals("a".repeat(47), spaced?.title)

        val emoji = "😀".repeat(60)
        val cut = HandoffPayloads.of(session(title = emoji))?.title
        assertEquals(48 * 2, cut?.length)
        assertTrue(cut?.last()?.isLowSurrogate() == true)
    }

    @Test
    fun `ids that are too long for a payload drop the source name then shrink the title then give up`() {
        val big = "x".repeat(820)
        val shrunk = assertNotNull(HandoffPayloads.of(session(sourceId = big, mangaId = "m", chapterId = "c")))
        assertNull(shrunk.sourceLabel)
        assertNotNull(shrunk.title)

        assertNull(HandoffPayloads.of(session(sourceId = big, mangaId = big, chapterId = big)))
    }

    @Test
    fun `non ascii text counts twice against the limit`() {
        val ids = "m".repeat(700)
        // 700 ascii characters of id and the cut title fit in 900 bytes ...
        assertNotNull(HandoffPayloads.of(session(mangaId = ids)))
        // ... but one wide character in the title makes the whole plist two bytes a character, and 700 ids no longer fit.
        assertNull(HandoffPayloads.of(session(title = "\u3042".repeat(48), mangaId = ids)))
    }

    @Test
    fun `a new chapter or a move of two percent is worth offering again`() {
        val first = assertNotNull(HandoffPayloads.of(session(progress = 0.10)))

        assertTrue(HandoffPayloads.worthRepublishing(null, first))
        assertFalse(HandoffPayloads.worthRepublishing(first, assertNotNull(HandoffPayloads.of(session(progress = 0.11)))))
        assertTrue(HandoffPayloads.worthRepublishing(first, assertNotNull(HandoffPayloads.of(session(progress = 0.13)))))
        assertTrue(
            HandoffPayloads.worthRepublishing(first, assertNotNull(HandoffPayloads.of(session(progress = 0.10, chapterId = "c180")))),
        )
        assertTrue(HandoffPayloads.worthRepublishing(first, assertNotNull(HandoffPayloads.of(session(progress = 0.10, mangaId = "other")))))
    }

    @Test
    fun `a payload that arrives is a place to open`() {
        val target = assertNotNull(HandoffPayloads.target("asura", "solo", "c1", 3, 0.5, "Solo", "Asura", true))

        assertEquals(SeriesRef("asura", "solo"), target.series)
        assertEquals("c1", target.chapterId)
        assertEquals(3, target.chapterIndex)
        assertEquals(0.5, target.progress)
        assertEquals("Solo", target.title)
        assertTrue(target.isNovel)
    }

    @Test
    fun `an incomplete or local payload is not a place`() {
        assertNull(HandoffPayloads.target(null, "m", "c", 0, null, null, null, false))
        assertNull(HandoffPayloads.target("e", "", "c", 0, null, null, null, false))
        assertNull(HandoffPayloads.target("e", "m", null, 0, null, null, null, false))
        assertNull(HandoffPayloads.target(HandoffPayloads.LOCAL_SOURCE_ID, "m", "c", 0, null, null, null, false))
    }

    @Test
    fun `progress that arrives is clamped and missing words stay missing`() {
        val target = assertNotNull(HandoffPayloads.target("e", "m", "c", 0, 4.0, "", "", false))
        assertEquals(1.0, target.progress)
        assertNull(target.title)
        assertNull(target.sourceLabel)
        assertNull(HandoffPayloads.target("e", "m", "c", 0, Double.NaN, null, null, false)?.progress)
        assertNull(HandoffPayloads.target("e", "m", "c", 0, null, null, null, false)?.progress)
    }
}
