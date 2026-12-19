package moe.boundless.feature.browse.catalog

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.catalog.CatalogCopy
import moe.boundless.core.model.catalog.CatalogEntry
import moe.boundless.core.model.catalog.CatalogFolding
import moe.boundless.core.model.parseMangaStatus
import moe.boundless.data.sources.catalog.CatalogSort

/** The sources the catalogue reads, and the rules its cards pass. Built once per change of sources or rules. */
internal class CatalogScope(
    sources: List<InstalledSource>,
    private val rules: ContentRules,
) {
    /** Enabled, unlocked, not built in, in the reader's order. */
    val readable: List<InstalledSource> =
        sources.distinctBy { it.id }.filter { it.enabled && it.browsable && !rules.isSourceLocked(it) }

    val ids: Set<String> = readable.mapTo(LinkedHashSet()) { it.id }

    /** Whether [other] reads the same sources under the same rules, so cards made for one stand for the other. */
    fun sameAs(other: CatalogScope?): Boolean = other != null && other.rules == rules && other.readable == readable

    private val order: List<String> = readable.map { it.id }
    private val byId: Map<String, InstalledSource> = readable.associateBy { it.id }

    /**
     * Cards for [copies] in their order. A work is judged whole: if the rules hide any copy, the card goes, since the title page
     * would hide it too; if any copy is blurred, the card is blurred until [revealed] holds its id.
     */
    fun cards(
        copies: List<CatalogCopy>,
        revealed: Set<String>,
    ): List<CatalogCard> {
        val readableCopies = copies.filter { it.series.sourceId in byId }
        return CatalogFolding.fold(readableCopies, order).mapNotNull { entry ->
            var blur = false
            for (copy in entry.copies) {
                // The source's floor and the rating the reader raised this one title to both count.
                when (rules.actionFor(copy.series, byId.getValue(copy.series.sourceId), copy.contentRating, copy.tags)) {
                    ContentAction.Hide -> {
                        return@mapNotNull null
                    }

                    ContentAction.Blur -> {
                        blur = true
                    }

                    ContentAction.Show -> {}
                }
            }
            card(entry, blur && entry.id !in revealed)
        }
    }

    private fun card(
        entry: CatalogEntry,
        blurred: Boolean,
    ): CatalogCard {
        val face = entry.face
        val source = byId[face.series.sourceId]
        return CatalogCard(
            id = entry.id,
            series = face.series,
            title = face.title,
            cover =
                face.image?.takeIf { it.isNotBlank() }?.let {
                    ImageRef(url = it, sourceId = face.series.sourceId, headers = face.headers)
                },
            coverBlurred = blurred,
            chapterCount = entry.chapterCount,
            status = parseMangaStatus(face.status, fallbackCompleted = false),
            rating = face.contentRating,
            sourceName = source?.name ?: face.series.sourceId,
            sourceCount = entry.sourceCount,
            novel = face.medium == SourceMedium.Novel || (face.medium == null && source?.medium == SourceMedium.Novel),
            otherKind = entry.otherKind,
        )
    }
}

internal fun CatalogKind.medium(): SourceMedium? =
    when (this) {
        CatalogKind.All -> null
        CatalogKind.Comics -> SourceMedium.Comics
        CatalogKind.Novels -> SourceMedium.Novel
    }

internal fun CatalogOrder.sort(): CatalogSort =
    when (this) {
        CatalogOrder.Latest -> CatalogSort.Latest
        CatalogOrder.Popular -> CatalogSort.Popular
        CatalogOrder.Name -> CatalogSort.Name
        CatalogOrder.Chapters -> CatalogSort.Chapters
    }
