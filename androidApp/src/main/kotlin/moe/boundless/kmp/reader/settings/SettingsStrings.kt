package moe.boundless.kmp.reader.settings

import androidx.annotation.StringRes
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.kmp.R

/** The string resource of each fixed thing the screens name: the tap grid's areas and actions, the value formats, the editor's lines. */
internal object SettingsStrings {
    /** The name of a tap grid area. */
    @StringRes
    fun of(area: TapGridArea): Int =
        when (area) {
            TapGridArea.TopLeft -> R.string.reader_settings_ui_area_topLeft
            TapGridArea.TopCenter -> R.string.reader_settings_ui_area_topCenter
            TapGridArea.TopRight -> R.string.reader_settings_ui_area_topRight
            TapGridArea.MiddleLeft -> R.string.reader_settings_ui_area_middleLeft
            TapGridArea.MiddleCenter -> R.string.reader_settings_ui_area_middleCenter
            TapGridArea.MiddleRight -> R.string.reader_settings_ui_area_middleRight
            TapGridArea.BottomLeft -> R.string.reader_settings_ui_area_bottomLeft
            TapGridArea.BottomCenter -> R.string.reader_settings_ui_area_bottomCenter
            TapGridArea.BottomRight -> R.string.reader_settings_ui_area_bottomRight
        }

    /** The name of a tap grid action; Show Menu opens the page actions in a comic and the reading settings in a novel. */
    @StringRes
    fun of(
        action: TapGridAction,
        kind: ReadingSettingsKind,
    ): Int =
        when (action) {
            TapGridAction.None -> {
                R.string.reader_settings_ui_action_none
            }

            TapGridAction.NextPage -> {
                R.string.reader_settings_ui_action_nextPage
            }

            TapGridAction.PreviousPage -> {
                R.string.reader_settings_ui_action_previousPage
            }

            TapGridAction.NextChapter -> {
                R.string.reader_settings_ui_action_nextChapter
            }

            TapGridAction.PreviousChapter -> {
                R.string.reader_settings_ui_action_previousChapter
            }

            TapGridAction.ToggleControls -> {
                R.string.reader_settings_ui_action_toggleControls
            }

            TapGridAction.ShowMenu -> {
                when (kind) {
                    ReadingSettingsKind.Comics, ReadingSettingsKind.General -> R.string.reader_settings_ui_action_showMenu_comics
                    ReadingSettingsKind.Novels -> R.string.reader_settings_ui_action_showMenu_novels
                }
            }
        }

    /** The name of a reader kind on the switch. */
    @StringRes
    fun of(kind: ReadingSettingsKind): Int =
        when (kind) {
            ReadingSettingsKind.General -> R.string.reader_settings_ui_kind_general
            ReadingSettingsKind.Comics -> R.string.reader_settings_ui_kind_comics
            ReadingSettingsKind.Novels -> R.string.reader_settings_ui_kind_novels
        }

    /** The format of a slider value, or null for a bare number. The number is its first argument. */
    @StringRes
    fun of(kind: ValueKind): Int? =
        when (kind) {
            ValueKind.Percent -> R.string.reader_settings_ui_value_percent
            ValueKind.Points -> R.string.reader_settings_ui_value_points
            ValueKind.Milliseconds -> R.string.reader_settings_ui_value_milliseconds
            ValueKind.Multiplier -> R.string.reader_settings_ui_value_multiplier
            ValueKind.Seconds -> R.string.reader_settings_ui_value_seconds
            ValueKind.PixelsPerSecond -> R.string.reader_settings_ui_value_pixels_per_second
            ValueKind.EveryPage -> R.string.reader_settings_ui_value_every_page
            ValueKind.EveryPages -> R.string.reader_settings_ui_value_every_pages
            ValueKind.Off -> R.string.reader_settings_ui_value_off
            ValueKind.Plain -> null
        }

    /** The line under the grid. */
    @StringRes
    fun of(caption: GridCaption): Int =
        when (caption) {
            GridCaption.OffComics -> R.string.reader_settings_ui_grid_caption_off_comics
            GridCaption.OffNovels -> R.string.reader_settings_ui_grid_caption_off_novels
            GridCaption.OnComics -> R.string.reader_settings_ui_grid_caption_on_comics
            GridCaption.OnNovels -> R.string.reader_settings_ui_grid_caption_on_novels
        }

    /** The label of an item of the editor's overflow menu. */
    @StringRes
    fun of(item: GridMenuItem): Int =
        when (item) {
            GridMenuItem.ResetToDefaults -> R.string.reader_settings_ui_grid_reset
            GridMenuItem.ClearAll -> R.string.reader_settings_ui_grid_clear
            GridMenuItem.UsePresets -> R.string.reader_settings_ui_grid_presets
        }

    /** The title of the alert that Reset to Defaults and Use Preset Layouts ask, or null for Clear All, which does not ask. */
    @StringRes
    fun confirmTitle(item: GridMenuItem): Int? =
        when (item) {
            GridMenuItem.ResetToDefaults -> R.string.reader_settings_ui_grid_reset_title
            GridMenuItem.UsePresets -> R.string.reader_settings_ui_grid_presets_title
            GridMenuItem.ClearAll -> null
        }

    /** The message of that alert; the reset names the settings the seed comes from, which differ between the readers. */
    @StringRes
    fun confirmMessage(
        item: GridMenuItem,
        kind: ReadingSettingsKind,
    ): Int? =
        when (item) {
            GridMenuItem.ResetToDefaults -> {
                when (kind) {
                    ReadingSettingsKind.Comics, ReadingSettingsKind.General -> R.string.reader_settings_ui_grid_reset_message_comics
                    ReadingSettingsKind.Novels -> R.string.reader_settings_ui_grid_reset_message_novels
                }
            }

            GridMenuItem.UsePresets -> {
                R.string.reader_settings_ui_grid_presets_message
            }

            GridMenuItem.ClearAll -> {
                null
            }
        }

    /** The label of that alert's confirm button. */
    @StringRes
    fun confirmAction(item: GridMenuItem): Int? =
        when (item) {
            GridMenuItem.ResetToDefaults -> R.string.reader_settings_ui_grid_reset_action
            GridMenuItem.UsePresets -> R.string.reader_settings_ui_grid_presets_action
            GridMenuItem.ClearAll -> null
        }
}
