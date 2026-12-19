package moe.boundless.core.model.design

/** How heavy spinners and progress bars are drawn (the Flutter `ProgressWeight`). */
public enum class ProgressWeight(
    /** The name stored in the settings and the backup document. Never changes. */
    public val storedName: String,
    /** The factor applied to a stroke or a bar's height. */
    public val factor: Float,
) {
    Thin("thin", 0.6f),
    Regular("regular", 1f),
    Thick("thick", 1.6f),
    ;

    /** Building them. */
    public companion object {
        /** The weight stored as [stored]; a name this build does not know is [Regular]. */
        public fun parse(stored: String?): ProgressWeight = entries.firstOrNull { it.storedName == stored } ?: Regular
    }
}

/** Plain lines, or a gently moving wave (the Flutter `ProgressStyle`). */
public enum class ProgressStyle(
    /** The name stored in the settings and the backup document. Never changes. */
    public val storedName: String,
) {
    Standard("standard"),
    Wavy("wavy"),
    ;

    /** Building them. */
    public companion object {
        /** The style stored as [stored]; a name this build does not know is [Standard]. */
        public fun parse(stored: String?): ProgressStyle = entries.firstOrNull { it.storedName == stored } ?: Standard
    }
}
