package moe.boundless.core.model.library

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.parseMangaStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatusNamesTest {
    @Test
    fun `every listed text parses to the status it is listed under`() {
        for (status in MangaStatus.entries) {
            for (raw in StatusNames.rawNames(status)) {
                assertEquals(status, parseMangaStatus(raw), raw)
                assertEquals(status, parseMangaStatus(raw.lowercase()), raw)
            }
        }
    }

    @Test
    fun `unknown has no text and any other text parses to unknown`() {
        assertTrue(StatusNames.rawNames(MangaStatus.Unknown).isEmpty())
        assertEquals(MangaStatus.Unknown, parseMangaStatus("Paused"))
        assertEquals(MangaStatus.Unknown, parseMangaStatus(null))
    }

    @Test
    fun `no text is listed twice`() {
        assertEquals(StatusNames.allKnown.size, StatusNames.allKnown.toSet().size)
    }
}
