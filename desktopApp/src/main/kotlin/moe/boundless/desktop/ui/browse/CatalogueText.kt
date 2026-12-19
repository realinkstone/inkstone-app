package moe.boundless.desktop.ui.browse

import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.feature.browse.catalog.CatalogKind
import moe.boundless.feature.browse.catalog.CatalogKindMark
import moe.boundless.feature.browse.catalog.CatalogOrder

/** The words of the merged catalogue: the All Sources page, its grid, and the other copies on a title page. */
internal object CatalogueText {
    const val SEGMENTS = "Browse view"
    const val ALL_SOURCES = "All Sources"
    const val SOURCES = "Sources"

    const val LATEST = "Latest"
    const val POPULAR = "Popular"
    const val YOUR_CATALOGUE = "Your Catalogue"
    const val BY_SOURCE = "Browse by source"
    const val CATALOGUE_TITLE = "Catalogue"

    const val REFRESH = "Refresh"
    const val PROGRESS = "Catalogue progress"
    const val LOADING = "Loading the catalogue"
    const val EMPTY_TITLE = "Nothing seen yet"
    const val EMPTY_BODY = "Refresh to read the first pages of your sources. Titles you browse are added too."
    const val NO_MATCH_TITLE = "No titles"
    const val NO_MATCH_BODY = "Try a different search or filter."

    const val SEARCH_HINT = "Search the catalogue"
    const val SEARCH_CLEAR = "Clear search"
    const val ORDER = "Order"
    const val KINDS = "Kind"
    const val LOADING_MORE = "Loading more titles"
    const val SOURCE_OFF = "Not available"

    const val FIND = "Find on other sources"
    const val SEARCH_AGAIN = "Search again"
    const val FINDING = "Looking on your other sources"
    const val NOT_FOUND = "Not found on other sources"
    const val THIS_SOURCE = "This source"
    const val ALL_SOURCES_CHAPTERS = "All sources"
    const val CHAPTER_SCOPE = "Chapters from"
    const val ELSEWHERE = "Only on another source"
    const val OPEN_COPY = "Open on"

    fun kind(kind: CatalogKind): String =
        when (kind) {
            CatalogKind.All -> "All"
            CatalogKind.Comics -> "Comics"
            CatalogKind.Novels -> "Novels"
        }

    fun order(order: CatalogOrder): String =
        when (order) {
            CatalogOrder.Latest -> "Latest"
            CatalogOrder.Popular -> "Popular"
            CatalogOrder.Name -> "A to Z"
            CatalogOrder.Chapters -> "Most chapters"
        }

    /** The grid's title: the genre when one is set, else the row the See all came from. */
    fun gridTitle(
        tag: String,
        order: CatalogOrder,
    ): String =
        tag.ifBlank {
            when (order) {
                CatalogOrder.Latest -> LATEST
                CatalogOrder.Popular -> POPULAR
                CatalogOrder.Name, CatalogOrder.Chapters -> YOUR_CATALOGUE
            }
        }

    fun orderLabel(order: CatalogOrder): String = "$ORDER: ${order(order)}"

    fun titles(count: Int): String = if (count == 1) "1 title" else "$count titles"

    /** The line under a cover: "Source · 12 ch", or the source alone when it gave no count. */
    fun cardMeta(
        sourceName: String,
        chapters: Int?,
    ): String = if (chapters == null || chapters <= 0) sourceName else "$sourceName · $chapters ch"

    /** The badge of a work that other sources hold too. */
    fun more(others: Int): String = "+$others"

    /** The word on the cover of a novel, and of a comic that has its novel beside it. */
    fun kindMark(mark: CatalogKindMark): String =
        when (mark) {
            CatalogKindMark.Comic -> "Comic"
            CatalogKindMark.Novel -> "Novel"
        }

    fun kindDescription(mark: CatalogKindMark): String =
        when (mark) {
            CatalogKindMark.Comic -> "The comic. The novel of the same name is a separate card"
            CatalogKindMark.Novel -> "A novel"
        }

    fun moreDescription(others: Int): String = if (others == 1) "Also on 1 more source" else "Also on $others more sources"

    // "48,210 titles · 391 of 412 sources · building"; idle: "48,210 titles · 412 sources".
    fun progress(progress: CatalogProgress): String {
        val titles = "${"%,d".format(progress.titles)} ${if (progress.titles == 1) "title" else "titles"}"
        return if (progress.building) {
            "$titles · ${"%,d".format(progress.sourcesDone)} of ${"%,d".format(progress.sourcesTotal)} sources · building"
        } else {
            "$titles · ${"%,d".format(progress.sourcesTotal)} ${if (progress.sourcesTotal == 1) "source" else "sources"}"
        }
    }

    fun seeAll(row: String): String = "See all $row"

    fun alsoAvailable(count: Int): String = "Also available from ($count)"

    fun copyFacts(
        language: String?,
        chapters: Int?,
    ): String =
        listOfNotNull(
            language?.takeIf { it.isNotBlank() }?.uppercase(),
            chapters?.takeIf { it > 0 }?.let { if (it == 1) "1 ch" else "$it ch" },
        ).joinToString(" · ")

    fun extraChapters(count: Int): String = if (count == 1) "1 chapter only on other sources" else "$count chapters only on other sources"

    fun loadingLists(count: Int): String = if (count == 1) "Reading 1 more source" else "Reading $count more sources"

    fun failedLists(count: Int): String = if (count == 1) "1 source could not be read" else "$count sources could not be read"

    fun alsoOn(sources: List<String>): String = "also on ${sources.joinToString(", ")}"
}
