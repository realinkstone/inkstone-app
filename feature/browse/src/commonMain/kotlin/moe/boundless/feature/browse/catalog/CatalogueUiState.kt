package moe.boundless.feature.browse.catalog

import moe.boundless.core.common.NavRequest
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.catalog.CatalogProgress
import moe.boundless.core.model.design.CatalogueLayout

/** One work of the merged catalogue as a card: the face copy, and how many sources hold it. */
public data class CatalogCard(
    /** Unique per card. */
    val id: String,
    /** The copy that opens. */
    val series: SeriesRef,
    val title: String,
    val cover: ImageRef?,
    val coverBlurred: Boolean,
    /** The largest chapter count any source gave. */
    val chapterCount: Int?,
    val status: MangaStatus,
    val rating: ContentRating?,
    /** The face copy's source name. */
    val sourceName: String,
    /** How many sources hold the work, 1 or more. */
    val sourceCount: Int,
    val novel: Boolean,
    /** The same name also stands as the other kind, as its own card: a comic next to its novel. */
    val otherKind: Boolean = false,
) {
    /** The mark the card carries, or null for a plain comic: a novel always says so, a comic only beside its novel. */
    public val kindMark: CatalogKindMark?
        get() =
            when {
                novel -> CatalogKindMark.Novel
                otherKind -> CatalogKindMark.Comic
                else -> null
            }
}

/** Which kind a card says it is when the kind is not obvious. */
public enum class CatalogKindMark { Comic, Novel }

/** Which kind the catalogue shows. */
public enum class CatalogKind { All, Comics, Novels }

/** A genre row of the All Sources page. */
public data class CatalogGenre(
    val tag: String,
    /** Works carrying the tag. */
    val count: Int,
    val cards: List<CatalogCard>,
)

/** Where the All Sources page and its grid send the reader. */
public sealed interface CatalogueDestination {
    public data class OpenSeries(
        val series: SeriesRef,
    ) : CatalogueDestination

    /** The full grid, sorted by [sort] and filtered by [tag] (blank for none). */
    public data class OpenGrid(
        val sort: CatalogOrder,
        val tag: String,
    ) : CatalogueDestination
}

/** The orders the grid offers. */
public enum class CatalogOrder { Latest, Popular, Name, Chapters }

/** The All Sources page: the merged rows. */
public data class MergedCatalogueUiState(
    val isLoaded: Boolean = false,
    val kind: CatalogKind = CatalogKind.All,
    val latest: List<CatalogCard> = emptyList(),
    val popular: List<CatalogCard> = emptyList(),
    /** A to Z. */
    val catalogue: List<CatalogCard> = emptyList(),
    /** Works seen, for the kind chosen. */
    val catalogueCount: Int = 0,
    val genres: List<CatalogGenre> = emptyList(),
    /** How far the background build of the catalogue has come. */
    val progress: CatalogProgress = CatalogProgress(),
    /** Enabled, unlocked sources the page reads. */
    val sourceCount: Int = 0,
    /** What the page shows and how it looks, from Appearance. */
    val layout: CatalogueLayout = CatalogueLayout.Default,
    val navRequest: NavRequest<CatalogueDestination>? = null,
) {
    /** Pages are being fetched or wait for a turn. */
    public val isBuilding: Boolean get() = progress.building || (sourceCount > 0 && progress.sourcesTotal == 0)

    /** Nothing seen yet and nothing on its way. */
    public val isEmpty: Boolean get() = isLoaded && catalogueCount == 0 && !isBuilding
}

/** What the reader does on the All Sources page. */
public sealed interface MergedCatalogueEvent {
    /** Fetch every source's first pages again now. */
    public data object Refresh : MergedCatalogueEvent

    public data class SetKind(
        val kind: CatalogKind,
    ) : MergedCatalogueEvent

    public data class Open(
        val card: CatalogCard,
    ) : MergedCatalogueEvent

    /** Reveal a blurred cover. */
    public data class Reveal(
        val card: CatalogCard,
    ) : MergedCatalogueEvent

    public data class SeeAll(
        val sort: CatalogOrder,
        val tag: String,
    ) : MergedCatalogueEvent

    public data object NavHandled : MergedCatalogueEvent
}

/** The full grid of the merged catalogue. */
public data class CatalogueGridUiState(
    val isLoaded: Boolean = false,
    val cards: List<CatalogCard> = emptyList(),
    val total: Int = 0,
    val query: String = "",
    val tag: String = "",
    val kind: CatalogKind = CatalogKind.All,
    val order: CatalogOrder = CatalogOrder.Latest,
    val isLoadingMore: Boolean = false,
    val endReached: Boolean = false,
    val navRequest: NavRequest<CatalogueDestination>? = null,
)

public sealed interface CatalogueGridEvent {
    public data class SetQuery(
        val query: String,
    ) : CatalogueGridEvent

    public data class SetKind(
        val kind: CatalogKind,
    ) : CatalogueGridEvent

    public data class SetOrder(
        val order: CatalogOrder,
    ) : CatalogueGridEvent

    /** Clears the tag filter. */
    public data object ClearTag : CatalogueGridEvent

    /** The list came near its end. */
    public data object LoadMore : CatalogueGridEvent

    public data class Open(
        val card: CatalogCard,
    ) : CatalogueGridEvent

    public data class Reveal(
        val card: CatalogCard,
    ) : CatalogueGridEvent

    public data object NavHandled : CatalogueGridEvent
}
