package moe.boundless.kmp.reader.settings

/** How a picker shows its options. */
internal enum class PickerStyle {
    /** A small menu under the row. */
    Menu,

    /** A sheet of radio rows, for a long list. */
    Sheet,
}

/** The pure rule of the picker row. */
internal object PickerRules {
    /** The most options a menu holds; more than this open a sheet, which scrolls and shows the whole name of each. */
    const val MENU_MAX_OPTIONS: Int = 4

    /** The style for a picker with [optionCount] options. */
    fun style(optionCount: Int): PickerStyle = if (optionCount <= MENU_MAX_OPTIONS) PickerStyle.Menu else PickerStyle.Sheet
}
