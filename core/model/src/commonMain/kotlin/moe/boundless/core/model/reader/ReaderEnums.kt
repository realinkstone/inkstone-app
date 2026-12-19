package moe.boundless.core.model.reader

import kotlin.math.pow

/**
 * The name a reader setting has in the preference file and in a Flutter backup: the Dart enum `name`, which is the Kotlin
 * entry name with a lower case first letter (`PagedLtr` is `pagedLtr`). Kept in one rule so the importer of the backup slice
 * reads the same text.
 */
public val Enum<*>.storedName: String get() = name.replaceFirstChar { it.lowercaseChar() }

/** The entry of [E] stored as [name], or [fallback] for a null or unknown name (a newer build's value, a damaged file). */
public inline fun <reified E : Enum<E>> storedEnum(
    name: String?,
    fallback: E,
): E = if (name == null) fallback else enumValues<E>().firstOrNull { it.storedName == name } ?: fallback

/** Relative luminance of an ARGB colour, 0 to 1, the same formula as the Flutter `Color.computeLuminance`. */
public fun luminanceOf(argb: Int): Double {
    fun channel(shift: Int): Double {
        val v = ((argb shr shift) and 0xFF) / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/** Rotation lock of a reader. The Flutter app collapsed the older six values to these four. */
public enum class RotationLock {
    Automatic,
    Portrait,
    Landscape,
    PortraitUp,
}

/** How the colour tint of the dimmer composites onto the page under it. */
public enum class TintBlendMode {
    Normal,
    Multiply,
    Screen,
    Overlay,
    Difference,
    Saturation,
}

/** The tint of the dimmer overlay. Comics and novels each keep their own choice. */
public enum class DimmerColor(
    /** The tint as ARGB. */
    public val argb: Int,
) {
    Black(0xFF000000.toInt()),
    Warm(0xFFFF9500.toInt()),
    Red(0xFFD0021B.toInt()),
    Blue(0xFF0A84FF.toInt()),
}

/** Which connections may fetch pages nobody is looking at yet (the Flutter `NetworkGate`, stored by name). */
public enum class NetworkGate {
    Always,
    WifiOnly,
    Never,
}

/** The colour of the full screen refresh flash. White is the default; black is only ever a choice. */
public enum class FlashColor(
    /** The flash as ARGB. */
    public val argb: Int,
) {
    White(0xFFFFFFFF.toInt()),
    Black(0xFF000000.toInt()),
}

/** The centre line of a two page spread: nothing, a faint line, or a book gutter. */
public enum class SpineStyle {
    Off,
    Soft,
    Prominent,
}

/** How far a prominent crease reaches into the gutter. */
public enum class SpineWidth {
    Narrow,
    Medium,
    Wide,
}

/** Tap zone layouts of the readers (ported from Mihon's `ViewerNavigation`). */
public enum class TapZones {
    DefaultZones,
    LShaped,
    KindleInspired,
    Edges,
    RightAndLeft,
    Disabled,
}

/** What a tap or a long tap on a cell of the custom tap grid does. */
public enum class TapGridAction {
    None,
    NextPage,
    PreviousPage,
    NextChapter,
    PreviousChapter,
    ToggleControls,
    ShowMenu,
}

/** The nine cells of the custom tap grid, row by row. */
public enum class TapGridArea {
    TopLeft,
    TopCenter,
    TopRight,
    MiddleLeft,
    MiddleCenter,
    MiddleRight,
    BottomLeft,
    BottomCenter,
    BottomRight,
}

/** How the readers move from one chapter to the next. One setting for the comic and the novel reader. */
public enum class ChapterNavigationMode {
    Buttons,
    Pull,
    AutoAdvance,
    InfiniteScroll,
}

/** How far a pull must go before letting go opens a chapter. */
public enum class PullSensitivity(
    /** Logical pixels (dp, points) past the end. Normal is the distance used before the setting existed. */
    public val threshold: Double,
) {
    Light(56.0),
    Normal(80.0),
    Firm(120.0),
}

/** The old comic only chapter transition choice, kept so older saves round trip. Derived from [ChapterNavigationMode]. */
public enum class ChapterTransitionMode {
    Manual,
    AutoAdvance,
    InfiniteScroll,
}

/** An action the reader can pin as a round button over the page. New actions go at the end. */
public enum class ReaderFloatingButton {
    RotateScreen,
    AutoScroll,
    SharePage,
    DownloadChapter,
    JumpToPage,
    ReaderSettings,
}
