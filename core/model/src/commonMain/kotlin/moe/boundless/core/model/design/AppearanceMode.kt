package moe.boundless.core.model.design

/** Which display appearance the app renders (the Flutter `AppearanceMode`). [System] follows the OS light or dark setting. */
public enum class AppearanceMode(
    /** The Flutter enum name, kept so a Flutter backup restores the look. */
    public val storedName: String,
) {
    /** Follows the OS. A dark OS gives Dark, never AMOLED. */
    System("system"),

    /** The light surfaces. */
    Light("light"),

    /** The dark surfaces. */
    Dark("dark"),

    /** Dark with a true black page, so the pixels switch off. */
    Amoled("amoled"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The mode of a fresh install. */
        public val Default: AppearanceMode = Dark

        /** The mode stored as [name], or [Default] for an unknown name or null. */
        public fun parse(name: String?): AppearanceMode = entries.firstOrNull { it.storedName == name } ?: Default
    }
}
