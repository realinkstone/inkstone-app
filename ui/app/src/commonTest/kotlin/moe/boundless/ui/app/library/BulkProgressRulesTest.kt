package moe.boundless.ui.app.library

import moe.boundless.feature.library.LibraryBulkAction
import moe.boundless.feature.library.LibraryBulkProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BulkProgressRulesTest {
    private fun bulk(
        done: Int,
        total: Int,
    ) = LibraryBulkProgress(LibraryBulkAction.MarkRead, done, total)

    @Test
    fun `the strip fills by done of total`() {
        assertEquals(0.25f, BulkProgressRules.fractionOf(bulk(done = 1, total = 4)))
    }

    @Test
    fun `an action that has not begun shows an empty strip`() {
        assertEquals(0f, BulkProgressRules.fractionOf(bulk(done = 0, total = 10)))
    }

    @Test
    fun `a finished action shows a full strip`() {
        assertEquals(1f, BulkProgressRules.fractionOf(bulk(done = 10, total = 10)))
    }

    @Test
    fun `a count past the total still reads full`() {
        assertEquals(1f, BulkProgressRules.fractionOf(bulk(done = 12, total = 10)))
    }

    @Test
    fun `an unknown total shows the indeterminate strip`() {
        assertNull(BulkProgressRules.fractionOf(bulk(done = 0, total = 0)))
    }
}
