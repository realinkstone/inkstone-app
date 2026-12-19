package moe.boundless.core.model.translation

/** A language the on-device translator can write, by the code it uses. */
public data class TranslationLanguage(
    val code: String,
    val name: String,
    /** The language's own name for itself, when it differs from [name]. */
    val native: String? = null,
) {
    /** The name and, when there is one, the language's own name. */
    public val label: String get() = if (native == null) name else "$name ($native)"
}

/**
 * The languages the translator offers on one platform (the Flutter `translation_languages.dart`): every language ML Kit knows on
 * Android, the subset Apple's Translation framework has on Apple. A language is a source for pages only where the recognizer can read its
 * writing ([ocrScriptFor]).
 */
public class TranslationCatalog(
    private val apple: Boolean,
) {
    /** The languages listed in a picker here. */
    public val offered: List<TranslationLanguage> =
        if (apple) TranslationLanguages.all.filter { it.code in TranslationLanguages.appleCodes } else TranslationLanguages.all

    private val byCode: Map<String, TranslationLanguage> = TranslationLanguages.all.associateBy { it.code }

    /** The language for [code] when this platform's translator offers it. */
    public fun languageFor(code: String): TranslationLanguage? = byCode[code]?.takeIf { isOffered(code) }

    /** "French (Français)" for a known code, else the code itself. */
    public fun label(code: String): String = byCode[code]?.label ?: code

    /** Languages offered as a page's source language: the ones whose writing the recognizer reads. */
    public val readableSources: List<TranslationLanguage> = offered.filter { TranslationLanguages.ocrScriptFor(it.code) != null }

    /** Languages a novel can be translated from: every one the translator knows, since reading text needs no recognizer. */
    public val novelSources: List<TranslationLanguage> get() = offered

    /** The translation code for a BCP-47 language subtag, English when the translator has no such language. */
    public fun normalize(code: String): String {
        val mapped = TranslationLanguages.alias(code.lowercase())
        return if (isOffered(mapped) && byCode.containsKey(mapped)) mapped else "en"
    }

    /**
     * The translator's code for a language a text identifier or a book names ("fr", "ja", "zh-Hant", "nb", "iw", "fil"), or null when the
     * translator cannot translate it. Unlike [normalize] this never falls back to English, which is right for a target and wrong for a
     * source. Tags that say the text is transliterated ("ja-Latn", "ru-Latn") are not the language itself and give null too.
     */
    public fun translatorCodeFor(tag: String?): String? {
        if (tag == null) return null
        val lower = tag.lowercase().replace('_', '-')
        if (lower.isEmpty() || lower == "und") return null
        val parts = lower.split('-')
        if (parts.drop(1).any { it == "latn" }) return null
        val mapped = TranslationLanguages.alias(parts.first())
        return if (byCode.containsKey(mapped) && isOffered(mapped)) mapped else null
    }

    private fun isOffered(code: String): Boolean = !apple || code in TranslationLanguages.appleCodes
}

/** The table of languages and the rules that do not depend on the platform. */
public object TranslationLanguages {
    /** Every language ML Kit's offline translator knows. */
    public val all: List<TranslationLanguage> =
        listOf(
            TranslationLanguage("af", "Afrikaans"),
            TranslationLanguage("sq", "Albanian", "Shqip"),
            TranslationLanguage("ar", "Arabic", "العربية"),
            TranslationLanguage("be", "Belarusian", "Беларуская"),
            TranslationLanguage("bn", "Bengali", "বাংলা"),
            TranslationLanguage("bg", "Bulgarian", "Български"),
            TranslationLanguage("ca", "Catalan", "Català"),
            TranslationLanguage("zh", "Chinese", "中文"),
            TranslationLanguage("hr", "Croatian", "Hrvatski"),
            TranslationLanguage("cs", "Czech", "Čeština"),
            TranslationLanguage("da", "Danish", "Dansk"),
            TranslationLanguage("nl", "Dutch", "Nederlands"),
            TranslationLanguage("en", "English"),
            TranslationLanguage("eo", "Esperanto"),
            TranslationLanguage("et", "Estonian", "Eesti"),
            TranslationLanguage("fi", "Finnish", "Suomi"),
            TranslationLanguage("fr", "French", "Français"),
            TranslationLanguage("gl", "Galician", "Galego"),
            TranslationLanguage("ka", "Georgian", "ქართული"),
            TranslationLanguage("de", "German", "Deutsch"),
            TranslationLanguage("el", "Greek", "Ελληνικά"),
            TranslationLanguage("gu", "Gujarati", "ગુજરાતી"),
            TranslationLanguage("ht", "Haitian Creole", "Kreyòl ayisyen"),
            TranslationLanguage("he", "Hebrew", "עברית"),
            TranslationLanguage("hi", "Hindi", "हिन्दी"),
            TranslationLanguage("hu", "Hungarian", "Magyar"),
            TranslationLanguage("is", "Icelandic", "Íslenska"),
            TranslationLanguage("id", "Indonesian", "Bahasa Indonesia"),
            TranslationLanguage("ga", "Irish", "Gaeilge"),
            TranslationLanguage("it", "Italian", "Italiano"),
            TranslationLanguage("ja", "Japanese", "日本語"),
            TranslationLanguage("kn", "Kannada", "ಕನ್ನಡ"),
            TranslationLanguage("ko", "Korean", "한국어"),
            TranslationLanguage("lv", "Latvian", "Latviešu"),
            TranslationLanguage("lt", "Lithuanian", "Lietuvių"),
            TranslationLanguage("mk", "Macedonian", "Македонски"),
            TranslationLanguage("ms", "Malay", "Bahasa Melayu"),
            TranslationLanguage("mt", "Maltese", "Malti"),
            TranslationLanguage("mr", "Marathi", "मराठी"),
            TranslationLanguage("no", "Norwegian", "Norsk"),
            TranslationLanguage("fa", "Persian", "فارسی"),
            TranslationLanguage("pl", "Polish", "Polski"),
            TranslationLanguage("pt", "Portuguese", "Português"),
            TranslationLanguage("ro", "Romanian", "Română"),
            TranslationLanguage("ru", "Russian", "Русский"),
            TranslationLanguage("sk", "Slovak", "Slovenčina"),
            TranslationLanguage("sl", "Slovenian", "Slovenščina"),
            TranslationLanguage("es", "Spanish", "Español"),
            TranslationLanguage("sw", "Swahili", "Kiswahili"),
            TranslationLanguage("sv", "Swedish", "Svenska"),
            TranslationLanguage("tl", "Tagalog", "Filipino"),
            TranslationLanguage("ta", "Tamil", "தமிழ்"),
            TranslationLanguage("te", "Telugu", "తెలుగు"),
            TranslationLanguage("th", "Thai", "ไทย"),
            TranslationLanguage("tr", "Turkish", "Türkçe"),
            TranslationLanguage("uk", "Ukrainian", "Українська"),
            TranslationLanguage("ur", "Urdu", "اردو"),
            TranslationLanguage("vi", "Vietnamese", "Tiếng Việt"),
            TranslationLanguage("cy", "Welsh", "Cymraeg"),
        )

    /** The languages Apple's Translation framework can translate, fewer than the 59 ML Kit knows. */
    public val appleCodes: Set<String> =
        setOf("ar", "zh", "nl", "en", "fr", "de", "hi", "id", "it", "ja", "ko", "pl", "pt", "ru", "es", "th", "tr", "uk", "vi")

    private val latinSources: Set<String> =
        setOf(
            "af",
            "sq",
            "ca",
            "hr",
            "cs",
            "da",
            "nl",
            "en",
            "eo",
            "et",
            "fi",
            "fr",
            "gl",
            "de",
            "ht",
            "hu",
            "is",
            "id",
            "ga",
            "it",
            "lv",
            "lt",
            "ms",
            "mt",
            "no",
            "pl",
            "pt",
            "ro",
            "sk",
            "sl",
            "es",
            "sw",
            "sv",
            "tl",
            "tr",
            "vi",
            "cy",
        )

    private val rtl: Set<String> = setOf("ar", "he", "fa", "ur")

    /** The code a retired or regional language tag stands for. */
    internal fun alias(code: String): String =
        when (code) {
            "nb", "nn" -> "no"
            "iw" -> "he"
            "fil" -> "tl"
            "in" -> "id"
            else -> code
        }

    /**
     * The script to read a page in for source language [code], or null when the recognizer cannot read that language's writing (Cyrillic,
     * Arabic, Hebrew, Thai, Greek and the Indic scripts).
     */
    public fun ocrScriptFor(code: String): OcrScript? =
        when {
            code in latinSources -> OcrScript.Latin
            code == "ja" -> OcrScript.Japanese
            code == "ko" -> OcrScript.Korean
            code == "zh" -> OcrScript.Chinese
            else -> null
        }

    /** Whether text in language [code] is written right to left. */
    public fun isRtl(code: String): Boolean = code in rtl

    /** The language packs translating [source] into [target] needs: both, and English as the middle step when neither is English. */
    public fun packsFor(
        source: String,
        target: String,
    ): Set<String> =
        buildSet {
            add(source)
            add(target)
            if (source != "en" && target != "en") add("en")
        }
}
