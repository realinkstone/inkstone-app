package moe.boundless.kmp.reader.sheets

import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.ui.adaptive.WindowWidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SheetLayoutRulesTest {
    @Test
    fun `a phone held upright gets a bottom sheet`() {
        assertFalse(SheetLayoutRules.usesSideSheet(WindowWidthClass.Compact))
    }

    @Test
    fun `a wider window gets a side sheet`() {
        assertTrue(SheetLayoutRules.usesSideSheet(WindowWidthClass.Medium))
        assertTrue(SheetLayoutRules.usesSideSheet(WindowWidthClass.Expanded))
    }

    @Test
    fun `a window class follows the width lines`() {
        assertFalse(SheetLayoutRules.usesSideSheet(WindowWidthClass.fromWidthDp(411)))
        assertTrue(SheetLayoutRules.usesSideSheet(WindowWidthClass.fromWidthDp(600)))
        assertTrue(SheetLayoutRules.usesSideSheet(WindowWidthClass.fromWidthDp(915)))
    }

    @Test
    fun `the quick settings ask for the holder of the reader that is open`() {
        assertEquals(ReadingSettingsKind.Comics, SheetLayoutRules.settingsKind(ReaderKind.Comic))
        assertEquals(ReadingSettingsKind.Novels, SheetLayoutRules.settingsKind(ReaderKind.Novel))
        assertEquals(ReadingSettingsKind.Comics, SheetLayoutRules.settingsKind(null))
    }

    @Test
    fun `a tall sheet leaves room for the drag handle`() {
        assertTrue(SheetLayoutRules.BOTTOM_HEIGHT_SHARE < 1f)
        assertTrue(SheetLayoutRules.BOTTOM_HEIGHT_SHARE > 0.5f)
    }
}
