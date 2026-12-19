package moe.boundless.feature.reader.settings

import moe.boundless.core.model.reader.ComicReaderSettings
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.storedName
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.feature.reader.settings.specs.ComicSpecGroups
import moe.boundless.feature.reader.settings.specs.NovelSpecGroups
import kotlin.math.roundToInt

/**
 * One setting as the pages see it: its key, how to show it for the settings in force, and how to change it. [row] returns null
 * when the setting is not offered here, either because the device cannot do it (a volume key switch where
 * `ReaderDevice.supportsVolumeKeys` is false) or because the settings in force leave it out (Pull Sensitivity outside Pull).
 * [apply] gets the value the row sent; it is called only with a value of the row's own kind. [offered] is the device half of the
 * rule alone: a write for a row the device never offers is dropped, a write for a row the settings merely hide is not.
 */
internal class SettingSpec<S>(
    val id: String,
    val row: (settings: S, device: ReaderDevice) -> SettingRow?,
    val apply: (settings: S, value: SettingValue) -> S,
    val offered: (device: ReaderDevice) -> Boolean = { true },
)

/** The value an event carries to [SettingSpec.apply]. */
internal sealed interface SettingValue {
    data class Flag(
        val on: Boolean,
    ) : SettingValue

    data class Number(
        val value: Double,
    ) : SettingValue

    data class Option(
        val id: String,
    ) : SettingValue
}

/**
 * Builders that keep each spec to a line. [offered] is the device gate; [shown] hides the row for the settings in force; [enabled]
 * keeps it on screen but unusable (Crop Amount while cropping is off), so a page does not jump when a switch above it flips.
 */
internal object Specs {
    fun <S> toggle(
        id: String,
        get: (S) -> Boolean,
        set: (S, Boolean) -> S,
        offered: (ReaderDevice) -> Boolean = { true },
        shown: (S, ReaderDevice) -> Boolean = { _, _ -> true },
        enabled: (S, ReaderDevice) -> Boolean = { _, _ -> true },
        hint: (S) -> String? = { null },
        deviceHint: (S, ReaderDevice) -> String? = { _, _ -> null },
    ): SettingSpec<S> =
        SettingSpec(
            id,
            { s, d -> if (offered(d) && shown(s, d)) SettingRow.Toggle(id, get(s), enabled(s, d), hint(s) ?: deviceHint(s, d)) else null },
            { s, v -> if (v is SettingValue.Flag) set(s, v.on) else s },
            offered,
        )

    fun <S> slider(
        id: String,
        min: Double,
        max: Double,
        step: Double,
        get: (S) -> Double,
        set: (S, Double) -> S,
        offered: (ReaderDevice) -> Boolean = { true },
        shown: (S, ReaderDevice) -> Boolean = { _, _ -> true },
        enabled: (S, ReaderDevice) -> Boolean = { _, _ -> true },
    ): SettingSpec<S> =
        SettingSpec(
            id,
            { s, d -> if (offered(d) && shown(s, d)) SettingRow.Slider(id, get(s), min, max, step, enabled(s, d)) else null },
            { s, v -> if (v is SettingValue.Number) set(s, v.value.coerceIn(min, max)) else s },
            offered,
        )

    /** A slider over a whole number field: the value is rounded before it is stored. */
    fun <S> intSlider(
        id: String,
        min: Int,
        max: Int,
        step: Int,
        get: (S) -> Int,
        set: (S, Int) -> S,
        offered: (ReaderDevice) -> Boolean = { true },
        shown: (S, ReaderDevice) -> Boolean = { _, _ -> true },
        enabled: (S, ReaderDevice) -> Boolean = { _, _ -> true },
    ): SettingSpec<S> =
        slider(
            id,
            min.toDouble(),
            max.toDouble(),
            step.toDouble(),
            { get(it).toDouble() },
            { s, v -> set(s, v.roundToInt()) },
            offered,
            shown,
            enabled,
        )

    /** A picker over [options], which may be fewer than the enum has (the dark pages only). An id outside them changes nothing. */
    fun <S, E : Enum<E>> choice(
        id: String,
        options: List<E>,
        get: (S) -> E,
        set: (S, E) -> S,
        offered: (ReaderDevice) -> Boolean = { true },
        shown: (S, ReaderDevice) -> Boolean = { _, _ -> true },
        enabled: (S, ReaderDevice) -> Boolean = { _, _ -> true },
    ): SettingSpec<S> {
        val choices = options.map { SettingOption(it.storedName) }
        return SettingSpec(
            id,
            { s, d ->
                if (offered(d) && shown(s, d)) SettingRow.Choice(id, choices, get(s).storedName, enabled(s, d)) else null
            },
            { s, v -> options.firstOrNull { v is SettingValue.Option && it.storedName == v.id }?.let { set(s, it) } ?: s },
            offered,
        )
    }

    /** A row that edits through events of its own (the tap grid, the pinned buttons, a button): applying a plain value does nothing. */
    fun <S> custom(
        id: String,
        row: (S, ReaderDevice) -> SettingRow?,
        offered: (ReaderDevice) -> Boolean = { true },
    ): SettingSpec<S> = SettingSpec(id, { s, d -> if (offered(d)) row(s, d) else null }, { s, _ -> s }, offered)
}

/** The same spec, shown only while [condition] holds: the quick sheet leaves out what its mode makes meaningless. */
internal fun <S> SettingSpec<S>.onlyWhen(condition: (S, ReaderDevice) -> Boolean): SettingSpec<S> =
    SettingSpec(id, { s, d -> if (condition(s, d)) row(s, d) else null }, apply, offered)

/** The same spec on the quick sheet only where the window is large; a phone leaves the row to the full page. */
internal fun <S> SettingSpec<S>.onLargeWindowOnly(): SettingSpec<S> = onlyWhen { _, d -> d.isLargeWindow }

/** A section of a page: its id and the specs that make its rows, in order. */
internal typealias SpecSection<S> = Pair<String, List<SettingSpec<S>>>

/**
 * The tables of comic settings the pages are built from, in the sections of the Flutter screen as the reader design lists them
 * (section 10.3). [sections] is the Reading settings page; [quickSections] is the quick settings sheet of an open reader, the
 * Flutter sheet's own sections in its order, built from the same specs so a change on one shows on the other. The sheet's
 * Rotation and Privacy sections come before these and are the holder's.
 */
internal object ComicSpecs {
    val sections: List<SpecSection<ComicReaderSettings>> = ComicSpecGroups.sections

    val quickSections: List<SpecSection<ComicReaderSettings>> = ComicSpecGroups.quickSections

    val all: List<SettingSpec<ComicReaderSettings>> = sections.flatMap { it.second }

    val byId: Map<String, SettingSpec<ComicReaderSettings>> = all.associateBy { it.id }
}

/** The novel counterpart of [ComicSpecs]. */
internal object NovelSpecs {
    val sections: List<SpecSection<NovelReaderSettings>> = NovelSpecGroups.sections

    val quickSections: List<SpecSection<NovelReaderSettings>> = NovelSpecGroups.quickSections

    val all: List<SettingSpec<NovelReaderSettings>> = sections.flatMap { it.second }

    val byId: Map<String, SettingSpec<NovelReaderSettings>> = all.associateBy { it.id }
}

/**
 * The rows the comic specs list that the reader session takes from the comics settings for novels too: how a chapter ends and the
 * next one opens (Chapter Navigation, its Pull rows and Preload), which chapters Next and Previous land on (the order and the three
 * skip rules), the chapter title card, and how soon the bars hide. A novel has no field of its own for them, so General shows them
 * and writes the comics settings; the Comics page no longer lists them as if they were comic only.
 */
internal object SharedFromComics {
    val ids: Set<String> =
        setOf(
            "chapterOrder",
            "skipFilteredChapters",
            "skipDuplicatedChapters",
            "skipSubChapters",
            "chapterNavigation",
            "pullSensitivity",
            "pullHaptics",
            "preloadNextChapter",
            "chapterTitleCard",
            "menuHideSensitivity",
            "showControlsOnScrollUp",
        )
}
