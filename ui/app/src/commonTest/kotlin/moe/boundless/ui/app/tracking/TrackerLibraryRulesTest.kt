package moe.boundless.ui.app.tracking

import kotlin.test.Test
import kotlin.test.assertEquals

class TrackerLibraryRulesTest {
    @Test
    fun `detail joins the parts that exist`() {
        assertEquals("Reading, Chapter 4, 8/10", libraryDetail("Reading", "Chapter 4", "8/10"))
    }

    @Test
    fun `detail leaves out a missing status and score`() {
        assertEquals("Chapter 4 of 9", libraryDetail(null, "Chapter 4 of 9", null))
    }
}
