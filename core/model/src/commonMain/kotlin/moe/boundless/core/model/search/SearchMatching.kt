package moe.boundless.core.model.search

import moe.boundless.core.model.SourceManga
import moe.boundless.core.model.library.LibraryRow

/** The pure rules of the Search tab: what a source's answer is cut down to, and which saved titles are suggested. */
public object SearchMatching {
    /** How many saved titles the Search tab suggests above the results. */
    public const val SUGGESTION_LIMIT: Int = 5

    /**
     * Keeps only what really matches [query] in title or author, title matches first (the Flutter `matchesSearchQuery`). A
     * source's own search can rank a result it found by a looser measure (a genre, a description, a fuzzy backend match) above a
     * real substring match, or return one with neither field matching at all.
     *
     * [scope] narrows it: Title and Author keep only that field's matches. Tag keeps the same title or author matches and moves
     * the ones whose tags also contain the query to the front, because a source's tags are often empty and its own ranking
     * decides the rest, so a tag filter would throw most results away. A blank query passes everything through.
     */
    public fun matches(
        results: List<SourceManga>,
        query: String,
        scope: SearchMatchScope = SearchMatchScope.All,
    ): List<SourceManga> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return results

        fun inTitle(manga: SourceManga) = manga.title.lowercase().contains(q)

        fun inAuthor(manga: SourceManga) = manga.author?.lowercase()?.contains(q) ?: false

        fun inTag(manga: SourceManga) = manga.tags.any { it.lowercase().contains(q) }
        return when (scope) {
            SearchMatchScope.Title -> {
                results.filter(::inTitle)
            }

            SearchMatchScope.Author -> {
                results.filter(::inAuthor)
            }

            SearchMatchScope.Tag -> {
                results.filter { (inTitle(it) || inAuthor(it)) && inTag(it) } +
                    results.filter { inTitle(it) && !inTag(it) } +
                    results.filter { !inTitle(it) && inAuthor(it) && !inTag(it) }
            }

            SearchMatchScope.All -> {
                results.filter(::inTitle) + results.filter { !inTitle(it) && inAuthor(it) }
            }
        }
    }

    /**
     * The saved titles to suggest for what the reader is typing: those whose title contains [query], the ones that start with it
     * first, then alphabetically (the Flutter `librarySuggestions`). Pass only the rows whose content action is Show: a hidden or
     * a blurred title is never named here. Blank text suggests nothing.
     */
    public fun suggestions(
        rows: List<LibraryRow>,
        query: String,
        limit: Int = SUGGESTION_LIMIT,
    ): List<LibraryRow> {
        val q = query.trim().lowercase()
        if (q.isEmpty() || limit <= 0) return emptyList()
        return rows
            .filter { it.titleKey.contains(q) }
            .sortedWith(compareBy<LibraryRow> { if (it.titleKey.startsWith(q)) 0 else 1 }.thenBy { it.titleKey })
            .take(limit)
    }
}
