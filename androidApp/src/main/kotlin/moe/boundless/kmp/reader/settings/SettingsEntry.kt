package moe.boundless.kmp.reader.settings

import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingRow

/** One line of the settings list: a section's heading or one of its rows. The key and the type are what the lazy list is given. */
internal sealed interface SettingsEntry {
    /** The stable key of the line. */
    val key: String

    /** The content type of the line, so the list reuses a layout only for the same kind of row. */
    val type: String

    /** The heading of the section [sectionId]. */
    data class Header(
        val sectionId: String,
    ) : SettingsEntry {
        override val key: String get() = "section:$sectionId"
        override val type: String get() = TYPE_HEADER
    }

    /** The [row] of the section [sectionId]. */
    data class Item(
        val sectionId: String,
        val row: SettingRow,
    ) : SettingsEntry {
        override val key: String get() = "row:$sectionId:${row.id}"
        override val type: String get() = typeOf(row)
    }

    /** The content types. */
    companion object {
        const val TYPE_HEADER: String = "header"
        const val TYPE_TOGGLE: String = "toggle"
        const val TYPE_SLIDER: String = "slider"
        const val TYPE_CHOICE: String = "choice"
        const val TYPE_ACTION: String = "action"
        const val TYPE_EDITOR: String = "editor"

        /** The content type of [row]: the tap grid and the floating buttons share the one of a row that opens an editor. */
        fun typeOf(row: SettingRow): String =
            when (row) {
                is SettingRow.Toggle -> TYPE_TOGGLE
                is SettingRow.Slider -> TYPE_SLIDER
                is SettingRow.Choice -> TYPE_CHOICE
                is SettingRow.Action -> TYPE_ACTION
                is SettingRow.TapGrid, is SettingRow.FloatingButtons -> TYPE_EDITOR
            }
    }
}

/** The lines of [state] in order: each section with rows gets its heading and then its rows. */
internal fun entriesOf(state: ReadingSettingsUiState): List<SettingsEntry> =
    buildList {
        for (section in state.sections) {
            if (section.rows.isEmpty()) continue
            add(SettingsEntry.Header(section.id))
            for (row in section.rows) add(SettingsEntry.Item(section.id, row))
        }
    }
