package moe.boundless.feature.settings.account

import moe.boundless.core.model.SeriesRef
import moe.boundless.data.library.ReadMarkChange
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PendingMarksTest {
    private val marks =
        listOf(
            ReadMarkChange(SeriesRef("src", "m|1"), listOf("c1"), true, 100L),
            ReadMarkChange(SeriesRef("src", "m2"), listOf("c \"2\""), false, 200L),
        )

    @Test
    fun `marks come back as they were kept`() {
        assertEquals(marks, PendingMarks.decode(PendingMarks.encode(marks)))
    }

    @Test
    fun `nothing waiting keeps nothing`() {
        assertNull(PendingMarks.encode(emptyList()))
        assertTrue(PendingMarks.decode(null).isEmpty())
    }

    @Test
    fun `text that cannot be read is no marks and no crash`() {
        assertTrue(PendingMarks.decode("not json").isEmpty())
        assertTrue(PendingMarks.decode("[{\"s\":1}]").isEmpty())
    }
}
