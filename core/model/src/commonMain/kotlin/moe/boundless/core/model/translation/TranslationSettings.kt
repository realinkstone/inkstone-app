package moe.boundless.core.model.translation

/** How a translated novel reads. */
public enum class NovelDisplay(
    /** The stored name, the Flutter `translated` and `bilingual`. */
    public val wire: String,
) {
    /** The translation alone. */
    Translated("translated"),

    /** The original above each translated paragraph. */
    Bilingual("bilingual"),
    ;

    /** Display names as they are stored. */
    public companion object {
        /** The display stored as [wire], the translation alone for anything else. */
        public fun fromWire(wire: String?): NovelDisplay = entries.firstOrNull { it.wire == wire } ?: Translated
    }
}

/**
 * Live Translation preferences (the Flutter `TranslationPreferencesStore`): which language pages are translated into, which one they are
 * read as, whether language packs may download over mobile data, and how novels are translated. Device local.
 */
public data class TranslationSettings(
    /** The language pages are translated into, or empty while it follows the language of the device. */
    val target: String = "",
    /** [AUTO], or the code of the language pages are read as. */
    val source: String = AUTO,
    /** Whether language packs download over Wi-Fi only. */
    val wifiOnly: Boolean = true,
    /** [AUTO], or the code of the language novels are read as. Unlike [source] this takes every language the translator knows. */
    val novelSource: String = AUTO,
    val novelDisplay: NovelDisplay = NovelDisplay.Translated,
    /** The titles that open translated, each the source id and the title id joined with a colon. */
    val novelAutoTitles: Set<String> = emptySet(),
) {
    /** True while the target still follows the language of the device. */
    val targetFollowsDevice: Boolean get() = target.isEmpty()

    /** The language pages are translated into: the saved choice, else the device's own language, else English. */
    public fun resolvedTarget(
        catalog: TranslationCatalog,
        device: DeviceLanguage,
    ): String = if (target.isEmpty()) catalog.normalize(device.tag()) else target

    /** Names of the auto values. */
    public companion object {
        /** The source value that means "work it out from the page or the text". */
        public const val AUTO: String = "auto"

        /** The key of a novel in [novelAutoTitles]. */
        public fun novelKey(
            sourceId: String,
            titleId: String,
        ): String = "$sourceId:$titleId"
    }
}

/** The language of the device as a BCP-47 language subtag ("fr", "en"), asked each time because the reader can change it in the system. */
public fun interface DeviceLanguage {
    /** The subtag. */
    public fun tag(): String
}

/** The device language of a platform that cannot tell. */
public object EnglishDevice : DeviceLanguage {
    override fun tag(): String = "en"
}
