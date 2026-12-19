package moe.boundless.core.model.catalog

import moe.boundless.core.model.library.duplicates.MIN_BOOK_TITLE_LENGTH
import moe.boundless.core.model.library.duplicates.normalizeTitle

/**
 * What a title database says about the work a catalogue title is: the name it is best known by, then every other name it goes by.
 * [record] names the record (`provider:id`) so a later answer for another name of the same work is the same record.
 */
public data class CatalogNames(
    val record: String,
    val names: List<String>,
)

/** Where one title name goes in the merged catalogue: its words, and the words of the name the database knows the work by. */
public data class CatalogAlias(
    /** The folded words of the name the catalogue title carries (`normalizeTitle(...).compact`). */
    val compact: String,
    /** The folded words of the name the database knows the work by. */
    val canonical: String,
    val record: String,
)

/**
 * Alternate titles from a title database, so "Omniscient Reader" and "Omniscient Reader's Viewpoint" are one work. The strict matching
 * of [catalogGroupKey] stays the rule: the key of a title is the key of the name the database knows its work by, only when the
 * database answered the title's own name exactly. Pure, so a test pins it.
 */
public object CatalogAliases {
    /** The folded words of a title: the part of its group key before the first bar. */
    public fun compactOf(title: String): String = normalizeTitle(title).compact

    /** The folded words a group key carries, or null for a title of its own (`solo:`), which has no words to rename. */
    public fun compactOfKey(key: String): String? = if (key.startsWith("solo:")) null else key.substringBefore('|')

    /** [key] with its words replaced by [canonical]: the sequel, numbers, editions and novel tag stay. */
    public fun rename(
        key: String,
        canonical: String,
    ): String {
        val bar = key.indexOf('|')
        return if (key.startsWith("solo:") || bar < 0) key else canonical + key.substring(bar)
    }

    /**
     * The alias [asked] has in [names], or null when it has none: no names, a name too short to stand for a work, the asked name
     * already being the one the database knows the work by, or the asked name not being one of the names at all (an answer that does
     * not name what was asked is another work).
     */
    public fun plan(
        asked: String,
        found: CatalogNames?,
    ): CatalogAlias? {
        if (found == null || found.names.isEmpty()) return null
        val from = compactOf(asked)
        val to = compactOf(found.names.first())
        if (codePoints(from) < MIN_BOOK_TITLE_LENGTH || codePoints(to) < MIN_BOOK_TITLE_LENGTH) return null
        if (from == to) return null
        if (found.names.none { compactOf(it) == from }) return null
        return CatalogAlias(compact = from, canonical = to, record = found.record)
    }

    private fun codePoints(text: String): Int {
        var count = 0
        var index = 0
        while (index < text.length) {
            index += if (text[index].isHighSurrogate() && index + 1 < text.length) 2 else 1
            count++
        }
        return count
    }
}
