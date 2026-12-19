package moe.boundless.kmp.player.logic

import moe.boundless.kmp.player.model.StreamOption
import java.text.Normalizer
import java.util.Locale

/** Streams a source lists once per spoken language ("Auto, French audio", "Portugués"). They are audio choices, not servers. */
internal object AudioVariants {
    private const val MAX_LENGTH = 24
    private val suffixes = listOf(" audio", " dubbed", " dub")

    private val names: Set<String> by lazy {
        buildSet {
            for (code in Locale.getISOLanguages()) {
                val own = Locale.forLanguageTag(code)
                add(fold(own.getDisplayLanguage(Locale.ENGLISH)))
                add(fold(own.getDisplayLanguage(own)))
            }
        }
    }

    private fun fold(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()

    /** The language name of a variant label, null when the label is an ordinary quality or server label. */
    fun language(label: String): String? {
        var text = label.trim()
        if (text.lowercase().endsWith(" audio") && text.contains(',')) text = text.substringAfterLast(',')
        for (suffix in suffixes) if (text.lowercase().endsWith(suffix)) text = text.dropLast(suffix.length)
        text = text.trim()
        if (text.isEmpty() || text.length > MAX_LENGTH || fold(text) !in names) return null
        return text.replaceFirstChar { it.uppercase() }
    }

    /** The options that are language variants, by place in the list. Player pages are never variants. */
    fun indices(options: List<StreamOption>): List<Int> =
        options.indices.filter {
            !options[it].isPending &&
                language(options[it].label) != null
        }

    /** What a server group lists: its plain options; a group of variants alone keeps one, the playing one when it is there. */
    fun shown(
        group: List<Int>,
        options: List<StreamOption>,
        playing: Int,
    ): List<Int> {
        val variants = indices(options).toSet()
        val plain = group.filter { it !in variants }
        return plain.ifEmpty { listOf(group.firstOrNull { it == playing } ?: group.first()) }
    }
}
