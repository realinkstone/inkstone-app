package moe.boundless.kmp.sources

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isUnspecified
import moe.boundless.kmp.ui.adaptive.WindowWidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReadableWidthTest {
    @Test
    fun `a compact or medium window is not capped`() {
        assertTrue(readableMaxWidth(WindowWidthClass.Compact).isUnspecified)
        assertTrue(readableMaxWidth(WindowWidthClass.Medium).isUnspecified)
    }

    @Test
    fun `an expanded window is capped at 720 dp`() {
        assertEquals(720.dp, readableMaxWidth(WindowWidthClass.Expanded))
    }

    @Test
    fun `the cap starts at the 840 dp line`() {
        assertTrue(readableMaxWidth(WindowWidthClass.fromWidthDp(839)).isUnspecified)
        assertEquals(720.dp, readableMaxWidth(WindowWidthClass.fromWidthDp(840)))
    }
}
