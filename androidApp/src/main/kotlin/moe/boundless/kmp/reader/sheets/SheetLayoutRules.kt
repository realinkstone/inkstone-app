package moe.boundless.kmp.reader.sheets

import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.ui.adaptive.WindowWidthClass

/** How the sheets are presented. Pure. */
internal object SheetLayoutRules {
    /** Whether a sheet is a side sheet: anything wider than a phone held upright. A bottom sheet has no room to grow in a wide window. */
    fun usesSideSheet(width: WindowWidthClass): Boolean = width != WindowWidthClass.Compact

    /** The share of the window's height a tall bottom sheet takes. */
    const val BOTTOM_HEIGHT_SHARE: Float = 0.9f

    /** The widest a side sheet grows, in dp. */
    const val SIDE_WIDTH_DP: Int = 420

    /** Which holder the quick settings sheet asks for: the kind of the reader that is open, comics until it is known. */
    fun settingsKind(kind: ReaderKind?): ReadingSettingsKind =
        if (kind ==
            ReaderKind.Novel
        ) {
            ReadingSettingsKind.Novels
        } else {
            ReadingSettingsKind.Comics
        }
}
