package moe.boundless.core.model.design

/**
 * The surface finish (the Flutter `ChromeFinish`). Liquid Glass is the only look: the look service resolves every stored finish as [Glass], and
 * [Flat] stays the stored default so a Flutter backup round trips untouched, and is the tier the look falls back to when glass cannot draw.
 */
public enum class ChromeFinish(
    /** The Flutter enum name, kept so a Flutter backup restores the look. */
    public val storedName: String,
) {
    /** Solid surfaces. */
    Flat("flat"),

    /** Glass surfaces, painted on Android and real on Apple where the OS has them. */
    Glass("glass"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The finish of a fresh install. */
        public val Default: ChromeFinish = Flat

        /** The finish stored as [name], or [Default] for an unknown name or null. */
        public fun parse(name: String?): ChromeFinish = entries.firstOrNull { it.storedName == name } ?: Default
    }
}
