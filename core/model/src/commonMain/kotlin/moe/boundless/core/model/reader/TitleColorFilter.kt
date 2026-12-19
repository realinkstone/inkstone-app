package moe.boundless.core.model.reader

/**
 * One title's own colour filter. When a title has one it replaces all six global colour fields for that title, so a reader never
 * has to guess which of them still follows the global value.
 */
public data class TitleColorFilter(
    /** Percent, 50 to 150, 100 unchanged. */
    val brightness: Double = 100.0,
    /** Percent, 50 to 150, 100 unchanged. */
    val contrast: Double = 100.0,
    /** Percent, 0 to 100, 100 unchanged. */
    val saturation: Double = 100.0,
    val grayscale: Boolean = false,
    val invert: Boolean = false,
    val paperEffect: Boolean = false,
) {
    /** Reading the stored form. */
    public companion object {
        /** The filter [settings] applies right now, the starting point the first time a title is edited. */
        public fun fromSettings(settings: ComicReaderSettings): TitleColorFilter =
            TitleColorFilter(
                brightness = settings.brightness,
                contrast = settings.contrast,
                saturation = settings.saturation,
                grayscale = settings.grayscale,
                invert = settings.invert,
                paperEffect = settings.paperEffect,
            )

        /** A filter with each value read leniently: a non finite number takes its default, others are held to their range. */
        public fun lenient(
            brightness: Double?,
            contrast: Double?,
            saturation: Double?,
            grayscale: Boolean?,
            invert: Boolean?,
            paperEffect: Boolean?,
        ): TitleColorFilter {
            fun read(
                value: Double?,
                fallback: Double,
                min: Double,
                max: Double,
            ): Double = if (value == null || !value.isFinite()) fallback else value.coerceIn(min, max)
            return TitleColorFilter(
                brightness = read(brightness, 100.0, 50.0, 150.0),
                contrast = read(contrast, 100.0, 50.0, 150.0),
                saturation = read(saturation, 100.0, 0.0, 100.0),
                grayscale = grayscale ?: false,
                invert = invert ?: false,
                paperEffect = paperEffect ?: false,
            )
        }
    }
}
