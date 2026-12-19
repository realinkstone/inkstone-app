package moe.boundless.core.model.design

/** The interface typeface (the Flutter `UiFont`). */
public enum class UiFont(
    /** The Flutter enum name, kept so a Flutter backup restores the look. */
    public val storedName: String,
) {
    /** The bundled Bricolage Grotesque. */
    Bricolage("bricolage"),

    /** The device face: SF on Apple, the phone's own font on Android. */
    System("system"),
    ;

    /** Reading stored names. */
    public companion object {
        /** The font of a fresh install. */
        public val Default: UiFont = Bricolage

        /** The font stored as [name], or [Default] for an unknown name or null. */
        public fun parse(name: String?): UiFont = entries.firstOrNull { it.storedName == name } ?: Default
    }
}
