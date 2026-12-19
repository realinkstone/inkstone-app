package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.core.model.reader.storedName
import moe.boundless.feature.reader.settings.ReadingSettingsKind

/** The tag names of the Reading settings screens. `ReaderSettingsTagsTest` pins each one. */
internal object ReaderSettingsTags {
    /** The prefix of every tag here. */
    const val PREFIX: String = "reader_settings_"

    /** The page of More. */
    const val PAGE: String = PREFIX + "page"

    /** The back button of the page. */
    const val BACK: String = PREFIX + "back"

    /** The Comics and Novels switch. */
    const val KIND_SWITCH: String = PREFIX + "kind"

    /** The list of sections and rows. */
    const val LIST: String = PREFIX + "list"

    /** The sample page above the Novels rows. */
    const val PREVIEW: String = PREFIX + "preview"

    /** The light and dark page switch in the corner of the preview. */
    const val PREVIEW_SWITCH: String = PREFIX + "preview_switch"

    /** The strip of ready made looks for the novel page. */
    const val PRESETS: String = PREFIX + "presets"

    /** One card of that strip, by the look's name. */
    fun preset(name: String): String = PREFIX + "preset_" + name

    /** The progress indicator before the settings are read. */
    const val LOADING: String = PREFIX + "loading"

    /** The radio sheet of a picker with many options. */
    const val CHOICE_SHEET: String = PREFIX + "choice_sheet"

    /** The confirm alert of a destructive button. */
    const val CONFIRM: String = PREFIX + "confirm"

    /** The confirm button of that alert. */
    const val CONFIRM_ACTION: String = PREFIX + "confirm_action"

    /** The cancel button of that alert. */
    const val CONFIRM_CANCEL: String = PREFIX + "confirm_cancel"

    /** The tap grid editor. */
    const val GRID_EDITOR: String = PREFIX + "grid_editor"

    /** The close button of the editor. */
    const val GRID_CLOSE: String = PREFIX + "grid_close"

    /** The overflow button of the editor. */
    const val GRID_MORE: String = PREFIX + "grid_more"

    /** Reset to Defaults in the overflow menu. */
    const val GRID_RESET: String = PREFIX + "grid_reset"

    /** Clear All in the overflow menu. */
    const val GRID_CLEAR: String = PREFIX + "grid_clear"

    /** Use Preset Layouts in the overflow menu. */
    const val GRID_PRESETS: String = PREFIX + "grid_presets"

    /** The line under the grid that says what the layout does now. */
    const val GRID_CAPTION: String = PREFIX + "grid_caption"

    /** The sheet of one cell. */
    const val CELL_SHEET: String = PREFIX + "cell_sheet"

    /** The sheet that picks the floating buttons. */
    const val FLOATING_SHEET: String = PREFIX + "floating_sheet"

    /** The line under the picks once four are chosen. */
    const val FLOATING_FULL: String = PREFIX + "floating_full"

    /** The kind segment for [kind]. */
    fun kind(kind: ReadingSettingsKind): String = PREFIX + "kind_" + kind.name.lowercase()

    /** The row of the setting [id]. */
    fun row(id: String): String = PREFIX + "row_" + id

    /** The heading of the section [id]. */
    fun header(id: String): String = PREFIX + "section_" + id

    /** The option [option] of the picker [id], in its menu or sheet. */
    fun option(
        id: String,
        option: String,
    ): String = PREFIX + "option_" + id + "_" + option

    /** The cell tile of [area]. */
    fun gridCell(area: TapGridArea): String = PREFIX + "grid_cell_" + area.storedName

    /** The radio row of [action] in the tap group of a cell sheet. */
    fun cellTap(action: TapGridAction): String = PREFIX + "cell_tap_" + action.storedName

    /** The radio row of [action] in the long tap group of a cell sheet. */
    fun cellLongTap(action: TapGridAction): String = PREFIX + "cell_long_tap_" + action.storedName

    /** The row of [button] in the floating button sheet. */
    fun floatingButton(button: ReaderFloatingButton): String = PREFIX + "floating_" + button.storedName
}
