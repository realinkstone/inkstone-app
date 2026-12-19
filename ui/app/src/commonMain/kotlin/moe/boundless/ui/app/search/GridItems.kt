package moe.boundless.ui.app.search

import androidx.compose.runtime.Immutable
import moe.boundless.core.images.ImageRef
import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.feature.search.SearchResultCard
import moe.boundless.feature.search.SearchSection

/** The content type of a source's header, so the grid reuses their composition work. */
internal const val HEADER_CONTENT_TYPE = "header"

/** The content type of every result card. */
internal const val CARD_CONTENT_TYPE = "card"

/** The content type of the "In your library" panel. */
internal const val SUGGESTIONS_CONTENT_TYPE = "suggestions"

/** The key of the panel. The others are `h:` and `c:` strings with a colon inside, so none can equal it. */
internal const val SUGGESTIONS_KEY = "suggestions"

/** One cell of the results grid, with everything its view draws already worked out, so a cell allocates nothing. */
@Immutable
internal sealed interface SearchGridItem {
    /** The key of the cell in the lazy grid. */
    val key: String

    /** The content type of the cell. */
    val contentType: String

    /** Whether the cell spans the full width of the grid. */
    val fullWidth: Boolean

    /** The saved titles that match the text, above the first source. */
    data class Suggestions(
        val items: List<LibrarySuggestion>,
    ) : SearchGridItem {
        override val key: String get() = SUGGESTIONS_KEY
        override val contentType: String get() = SUGGESTIONS_CONTENT_TYPE
        override val fullWidth: Boolean get() = true
    }

    /** The header of a source's block: its icon, its name and how many results it has. */
    data class Header(
        val section: SearchSection,
        val icon: ImageRef?,
        val count: SearchLabel,
    ) : SearchGridItem {
        override val key: String get() = GridKeys.header(section.sourceId)
        override val contentType: String get() = HEADER_CONTENT_TYPE
        override val fullWidth: Boolean get() = true
    }

    /** One result of source [sourceId]. [length] is the line under the title, or null when the source gave no count. */
    data class Card(
        val sourceId: String,
        val card: SearchResultCard,
        val length: SearchLabel?,
    ) : SearchGridItem {
        override val key: String get() = GridKeys.card(sourceId, card.mangaId)
        override val contentType: String get() = CARD_CONTENT_TYPE
        override val fullWidth: Boolean get() = false
    }
}

/** The keys of the headers and the cards. */
internal object GridKeys {
    fun header(sourceId: String): String = "h:$sourceId"

    fun card(
        sourceId: String,
        mangaId: String,
    ): String = "c:$sourceId:$mangaId"
}

/** Lays the sections out as the cells of one grid. */
internal object GridItems {
    /**
     * The cells for [sections], in order: [suggestions] first when there are any, then each source's header and its cards. A
     * cell whose key an earlier one already has is dropped, because a lazy grid throws on a repeated key; the holder keeps ids
     * unique, so this only guards the view.
     */
    fun of(
        sections: List<SearchSection>,
        suggestions: List<LibrarySuggestion>,
    ): List<SearchGridItem> {
        val items = ArrayList<SearchGridItem>(sections.sumOf { it.results.size + 1 } + 1)
        val keys = HashSet<String>()

        fun add(item: SearchGridItem) {
            if (keys.add(item.key)) items += item
        }
        if (suggestions.isNotEmpty()) add(SearchGridItem.Suggestions(suggestions))
        for (section in sections) {
            val icon = section.iconUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(url = it, sourceId = section.sourceId) }
            add(SearchGridItem.Header(section, icon, LabelRules.resultCount(section.resultCount)))
            for (card in section.results) {
                add(SearchGridItem.Card(section.sourceId, card, LabelRules.length(card.chapterCount, card.status)))
            }
        }
        return items
    }

    /** The place of the header of [sourceId] among [items], or -1 when that source has no block. */
    fun headerIndex(
        items: List<SearchGridItem>,
        sourceId: String,
    ): Int {
        val key = GridKeys.header(sourceId)
        return items.indexOfFirst { it.key == key }
    }
}
