package moe.boundless.core.model.design

import kotlin.math.roundToInt

/** What sits behind the app: the plain page, or artwork from the library, soft or clear. */
public enum class BackgroundStyle(
    /** The Flutter enum name, so a Flutter backup reads the same word. */
    public val storedName: String,
) {
    /** The plain page background. */
    Standard("standard"),

    /** Artwork behind the app, blurred soft. */
    Blurred("blurred"),

    /** Artwork behind the app, clear under the glass. */
    Gallery("gallery"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The style of a fresh install: nothing changes until the reader opts in. */
        public val Default: BackgroundStyle = Standard

        /** The style stored as [name], or [Default] for an unknown name or null. */
        public fun parse(name: String?): BackgroundStyle = entries.firstOrNull { it.storedName == name } ?: Default
    }
}

/** Which title the background artwork is the cover of. */
public enum class ArtworkSource(
    /** The Flutter enum name. */
    public val storedName: String,
) {
    /** The title read last. */
    LastRead("lastRead"),

    /** The title saved to the library last. */
    LastAdded("lastAdded"),

    /** The title whose latest chapter is the newest. */
    LastUpdated("lastUpdated"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The source of a fresh install. */
        public val Default: ArtworkSource = LastRead

        /** The source stored as [name] (a custom image reads as [Default]), or [Default] for an unknown name or null. */
        public fun parse(name: String?): ArtworkSource = entries.firstOrNull { it.storedName == name } ?: Default
    }
}

/** How opaque the artwork is, 0 to 100, on a fresh install. */
public const val ARTWORK_OPACITY_DEFAULT: Int = 60

/** How strong the dark wash over the artwork is, 0 to 100, on a fresh install. */
public const val ARTWORK_OVERLAY_DEFAULT: Int = 100

/** How much the artwork is blurred, 0 to 100, on a fresh install. */
public const val ARTWORK_BLUR_DEFAULT: Int = 35

private const val ARTWORK_STEP = 5
private const val ARTWORK_MAX = 100

/** A background level clamped to 0 to 100 and snapped to steps of 5, as the Flutter sliders store it. */
public fun normalizeArtworkLevel(value: Int): Int = (value.coerceIn(0, ARTWORK_MAX).toDouble() / ARTWORK_STEP).roundToInt() * ARTWORK_STEP
