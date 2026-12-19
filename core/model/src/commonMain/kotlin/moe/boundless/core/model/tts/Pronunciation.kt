package moe.boundless.core.model.tts

/** Where a pronunciation entry applies. A more specific one wins over a general one for the same text. */
public enum class PronunciationScope {
    /** Every title. */
    Global,

    /** Every title of one source; the entry's scope key is the source id. */
    Source,

    /** One title; the entry's scope key is `sourceId|mangaId`. */
    Title,
}

/** How an entry finds its text. */
public enum class MatchKind {
    /** The text as a whole word: letters or digits may not touch it. Characters of Chinese, Japanese and Korean have no spaces, so they are matched anywhere. */
    Word,

    /** The text wherever it appears, even inside a longer word. */
    Phrase,

    /** A regular expression; the match is replaced as a whole. */
    Regex,
}

/** What a hyphen in a respelling should do for an engine that reads it as a pause. */
public enum class HyphenStyle {
    /** Leave `doo-guh` as it is. */
    Keep,

    /** Say it as two words, `doo guh`. */
    Space,

    /** Say it as one word, `dooguh`. */
    Join,
}

/** What an engine can take, so one entry works on every engine. */
public data class EngineCapabilities(
    /** The engine takes phonemes (IPA) for a word, as the Apple voices and some Android voices do. */
    val supportsIpa: Boolean = false,
    val hyphen: HyphenStyle = HyphenStyle.Keep,
)

/**
 * One thing the reader wants said another way: [match] is found in the text and said as [say] (a respelling such as `doo-guh`) or
 * as the phonemes in [ipa] on an engine that takes them. It works on names written in Latin letters and on Chinese, Japanese and
 * Korean text alike, so `杜哥` can be said `doo-guh` the same way `Duge` is.
 */
public data class PronunciationEntry(
    val id: String,
    val match: String,
    /** What to say instead, spelled the way it sounds. Empty to use only [ipa]. */
    val say: String,
    /** IPA phonemes, such as `duːɡə`, for engines that take them. Without it an engine says [say]. */
    val ipa: String? = null,
    val kind: MatchKind = MatchKind.Word,
    val caseSensitive: Boolean = false,
    val scope: PronunciationScope = PronunciationScope.Global,
    /** The source id for [PronunciationScope.Source], `sourceId|mangaId` for [PronunciationScope.Title]. */
    val scopeKey: String? = null,
    val enabled: Boolean = true,
    /** A note for the reader, such as who the name belongs to. */
    val note: String? = null,
)

/** A stretch of [PronouncedText.text] an IPA engine says from phonemes. [start] is inclusive and [end] exclusive. */
public data class IpaSpan(
    val start: Int,
    val end: Int,
    val ipa: String,
)

/** Text ready for an engine: respellings put in, and the stretches that carry phonemes. */
public data class PronouncedText(
    val text: String,
    val spans: List<IpaSpan> = emptyList(),
)

/**
 * Applies a pronunciation dictionary to a sentence in one pass. The longest match at a place wins, a title's entry beats a source's
 * and a source's beats the general one, and what an entry puts in is never searched again, so one entry cannot trigger another. Pure,
 * so both platforms say a name the same way.
 */
public object PronunciationEngine {
    /** The entries of [entries] that apply to [sourceId] and [titleKey], enabled and valid. */
    public fun select(
        entries: List<PronunciationEntry>,
        sourceId: String?,
        titleKey: String?,
    ): List<PronunciationEntry> =
        entries.filter {
            it.enabled && it.match.isNotEmpty() &&
                when (it.scope) {
                    PronunciationScope.Global -> true
                    PronunciationScope.Source -> sourceId != null && it.scopeKey == sourceId
                    PronunciationScope.Title -> titleKey != null && it.scopeKey == titleKey
                }
        }

    /** [text] said the way [entries] (already selected) ask, for an engine with [capabilities]. */
    public fun apply(
        text: String,
        entries: List<PronunciationEntry>,
        capabilities: EngineCapabilities = EngineCapabilities(),
    ): PronouncedText {
        if (text.isEmpty() || entries.isEmpty()) return PronouncedText(text)
        val found = ArrayList<Hit>()
        for ((order, entry) in entries.withIndex()) collect(text, entry, order, found)
        if (found.isEmpty()) return PronouncedText(text)
        found.sortWith(
            compareBy<Hit> {
                it.start
            }.thenByDescending { it.end - it.start }.thenByDescending { rank(it.entry.scope) }.thenBy { it.order },
        )
        val chosen = ArrayList<Hit>()
        var until = 0
        for (hit in found) {
            if (hit.start >= until) {
                chosen += hit
                until = hit.end
            }
        }
        val builder = StringBuilder()
        val spans = ArrayList<IpaSpan>()
        var last = 0
        for (hit in chosen) {
            builder.append(text, last, hit.start)
            val original = text.substring(hit.start, hit.end)
            val ipa = hit.entry.ipa?.takeIf { it.isNotBlank() }
            val spoken =
                when {
                    ipa != null && capabilities.supportsIpa -> original
                    hit.entry.say.isNotBlank() -> hyphenated(hit.entry.say, capabilities.hyphen)
                    else -> original
                }
            val start = builder.length
            builder.append(spoken)
            if (ipa != null && capabilities.supportsIpa) spans += IpaSpan(start, builder.length, ipa)
            last = hit.end
        }
        builder.append(text, last, text.length)
        return PronouncedText(builder.toString(), spans)
    }

    private class Hit(
        val start: Int,
        val end: Int,
        val entry: PronunciationEntry,
        val order: Int,
    )

    private fun rank(scope: PronunciationScope): Int =
        when (scope) {
            PronunciationScope.Title -> 2
            PronunciationScope.Source -> 1
            PronunciationScope.Global -> 0
        }

    private fun hyphenated(
        say: String,
        style: HyphenStyle,
    ): String =
        when (style) {
            HyphenStyle.Keep -> say
            HyphenStyle.Space -> say.replace('-', ' ')
            HyphenStyle.Join -> say.replace("-", "")
        }

    private fun collect(
        text: String,
        entry: PronunciationEntry,
        order: Int,
        out: MutableList<Hit>,
    ) {
        if (entry.kind == MatchKind.Regex) {
            val regex =
                runCatching { if (entry.caseSensitive) Regex(entry.match) else Regex(entry.match, RegexOption.IGNORE_CASE) }.getOrNull()
                    ?: return
            for (m in regex.findAll(text)) {
                if (m.value.isNotEmpty()) out += Hit(m.range.first, m.range.last + 1, entry, order)
            }
            return
        }
        val needle = entry.match
        var from = 0
        while (from <= text.length - needle.length) {
            val at = text.indexOf(needle, from, ignoreCase = !entry.caseSensitive)
            if (at < 0) break
            val end = at + needle.length
            if (entry.kind == MatchKind.Phrase || wordBounded(text, at, end)) out += Hit(at, end, entry, order)
            from = at + 1
        }
    }

    // A word may not touch a letter or digit on a side where its own edge is a letter or digit of a spaced script.
    private fun wordBounded(
        text: String,
        start: Int,
        end: Int,
    ): Boolean {
        val first = text[start]
        val lastChar = text[end - 1]
        if (!isCjk(first) && first.isLetterOrDigit() && start > 0 && text[start - 1].isLetterOrDigit() &&
            !isCjk(text[start - 1])
        ) {
            return false
        }
        if (!isCjk(lastChar) && lastChar.isLetterOrDigit() && end < text.length && text[end].isLetterOrDigit() &&
            !isCjk(text[end])
        ) {
            return false
        }
        return true
    }

    /** True for Han, Hiragana, Katakana and Hangul characters, which are written without spaces. */
    public fun isCjk(c: Char): Boolean = c in '一'..'鿿' || c in '㐀'..'䶿' || c in '぀'..'ヿ' || c in '가'..'힯'
}
