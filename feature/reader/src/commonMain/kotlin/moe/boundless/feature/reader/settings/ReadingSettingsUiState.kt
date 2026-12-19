package moe.boundless.feature.reader.settings

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.reader.NovelPreset
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea

/** Which reader's settings a screen edits. */
public enum class ReadingSettingsKind {
    /** What both readers share: a switch or slider that exists, as the same kind of control, for comics and for novels. It writes both. */
    General,
    Comics,
    Novels,
}

/**
 * Where a settings holder is shown. It is a parameter of its own, not a guess from whether a title was passed: the page edits the
 * global settings; the sheet of an open reader also has a title, so its reading mode row writes the source's override and clears
 * the title's, and its colour filter rows write the title's own filter.
 */
public sealed interface ReadingSettingsSurface {
    /** The Reading settings page of More. Every row edits the global settings. */
    public data object Page : ReadingSettingsSurface

    /** The quick settings sheet of the reader of [series]. */
    public data class QuickSheet(
        val series: SeriesRef,
    ) : ReadingSettingsSurface
}

/** One choice of a [SettingRow.Choice]. [id] is the stored name, which a view maps to its string resource. */
public data class SettingOption(
    val id: String,
)

/**
 * A row of a settings page as data. The screens are generic over it: a view draws a toggle, a slider, a picker or a button for
 * each row and looks its text up in the platform's resources by [id] (the settings key, a `reading_` prefix on Android), so the
 * comic page's eighty rows are written once in shared code and tested once, and each platform only draws four kinds of row.
 * A section's heading is the resource `section_<id>` of its [SettingsSection.id].
 */
public sealed interface SettingRow {
    /** The settings key, such as `fullScreen`. */
    public val id: String

    /** False when the row is shown but cannot be used now (Crop Amount while cropping is off). */
    public val enabled: Boolean

    /**
     * A switch. Its hint is the resource `<id>_summary`, or `<hintId>` when a variant says something else (the Incognito Mode
     * row names the source's Always Incognito switch). A hint is a resource id, never a sentence.
     */
    public data class Toggle(
        override val id: String,
        val value: Boolean,
        override val enabled: Boolean = true,
        val hintId: String? = null,
    ) : SettingRow

    /** A slider or stepper over [min] to [max] in steps of [step]. */
    public data class Slider(
        override val id: String,
        val value: Double,
        val min: Double,
        val max: Double,
        val step: Double,
        override val enabled: Boolean = true,
    ) : SettingRow

    /** A picker over [options]; [selected] is the id of the one in force. */
    public data class Choice(
        override val id: String,
        val options: List<SettingOption>,
        val selected: String,
        override val enabled: Boolean = true,
    ) : SettingRow

    /** A button: Reset Novel Reader Settings, Clear All Title Filters. */
    public data class Action(
        override val id: String,
        val destructive: Boolean = false,
        override val enabled: Boolean = true,
    ) : SettingRow

    /** The custom tap grid: [grid] is the one in force, [custom] whether it replaces the preset. */
    public data class TapGrid(
        override val id: String,
        val grid: ReaderTapGrid?,
        val custom: Boolean,
        override val enabled: Boolean = true,
    ) : SettingRow

    /** The pinned buttons: the picks in order and the most that may be picked. */
    public data class FloatingButtons(
        override val id: String,
        val picks: List<ReaderFloatingButton>,
        val max: Int,
        override val enabled: Boolean = true,
    ) : SettingRow
}

/** A group of rows under one heading, numbered by the view in the order the sections come. */
public data class SettingsSection(
    val id: String,
    val rows: List<SettingRow>,
)

/** How many text replacement rules there are and how many of them run, for the Text Replacement row of the Novels page. */
public data class TextReplaceSummary(
    val total: Int,
    val on: Int,
)

/** Everything a Reading settings page, or the quick settings sheet, shows. */
public data class ReadingSettingsUiState(
    val kind: ReadingSettingsKind = ReadingSettingsKind.Comics,
    /** Page or quick sheet: the sheet adds the All Reading Settings button and scopes its rows to the title. */
    val surface: ReadingSettingsSurface = ReadingSettingsSurface.Page,
    val sections: List<SettingsSection> = emptyList(),
    /** How many titles have a colour filter of their own, for Clear All Title Filters. */
    val titleFilterCount: Int = 0,
    /** The text replacement rules, on the Novels page only; null elsewhere and where a graph has no rules. */
    val textReplace: TextReplaceSummary? = null,
    val isLoaded: Boolean = false,
    val message: UserMessage? = null,
)

/** What the reader can do on a settings page. */
public sealed interface ReadingSettingsEvent {
    /** Switches [id] on or off. */
    public data class SetToggle(
        val id: String,
        val value: Boolean,
    ) : ReadingSettingsEvent

    /** Sets a slider or stepper. The value is held to the row's range. */
    public data class SetNumber(
        val id: String,
        val value: Double,
    ) : ReadingSettingsEvent

    /** Chooses [option] of the picker [id]. */
    public data class SetChoice(
        val id: String,
        val option: String,
    ) : ReadingSettingsEvent

    /** Puts a whole look on the novel page: face, page, sizes and spacing. */
    public data class ApplyNovelPreset(
        val preset: NovelPreset,
    ) : ReadingSettingsEvent

    /** Runs the button [id]. */
    public data class Run(
        val id: String,
    ) : ReadingSettingsEvent

    /** Sets one cell of the custom tap grid. The first edit starts from the preset in force. */
    public data class SetTapGridCell(
        val area: TapGridArea,
        val tap: TapGridAction,
        val longTap: TapGridAction,
    ) : ReadingSettingsEvent

    /** Goes back to the preset layouts. */
    public data object UseTapPreset : ReadingSettingsEvent

    /** Clear All: every cell of the custom grid does nothing. */
    public data object ClearTapGrid : ReadingSettingsEvent

    /** Reset to Defaults: the custom grid goes back to the seed of the Tap Zones preset in force. The view asks first. */
    public data object ResetTapGrid : ReadingSettingsEvent

    /** Picks or unpicks a floating button. */
    public data class ToggleFloatingButton(
        val button: ReaderFloatingButton,
    ) : ReadingSettingsEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : ReadingSettingsEvent
}
