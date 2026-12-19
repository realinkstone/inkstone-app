package moe.boundless.ui.app.browse

import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.feature.browse.BrowseHomeUiState
import moe.boundless.feature.browse.BrowsePill
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.FeedChip
import moe.boundless.feature.browse.FeedSection
import moe.boundless.feature.browse.RailModule
import moe.boundless.feature.browse.SectionPhase
import moe.boundless.feature.browse.TitleCard
import moe.boundless.feature.browse.catalog.CatalogCard

/** A source of the Browse tab with the fields a test cares about. */
internal fun sourceItem(
    id: String,
    name: String = "Source $id",
): BrowseSourceItem =
    BrowseSourceItem(
        id = id,
        name = name,
        language = "en",
        medium = SourceMedium.Comics,
        rating = SourceContentRating.Safe,
        icon = null,
        pinned = false,
        locked = false,
    )

/** The state of the Browse tab with the sources given. */
internal fun homeState(
    vararg ids: String,
    selected: BrowsePill = BrowsePill.Info,
    loaded: Boolean = true,
    all: Boolean = false,
): BrowseHomeUiState =
    BrowseHomeUiState(
        sources = ids.map { sourceItem(it) },
        selected = selected,
        isLoaded = loaded,
        allSourcesOffered = all,
    )

/** A cover of a source's page. */
internal fun titleCard(
    mangaId: String = "m1",
    title: String = "Title",
    blurred: Boolean = false,
    chapters: Int? = 12,
): TitleCard =
    TitleCard(
        mangaId = mangaId,
        title = title,
        cover = null,
        coverBlurred = blurred,
        chapterCount = chapters,
        status = MangaStatus.Ongoing,
        rating = null,
    )

/** One feed of the List layout in the phase given. */
internal fun feedSection(
    id: String,
    phase: SectionPhase,
    module: RailModule = RailModule.Ledger,
    name: String = "Feed $id",
): FeedSection = FeedSection(FeedChip(id, name, pinned = false), phase, module)

/** A card of the merged catalogue. */
internal fun catalogCard(
    id: String = "c1",
    blurred: Boolean = false,
    chapters: Int? = 12,
    novel: Boolean = false,
    sources: Int = 1,
): CatalogCard =
    CatalogCard(
        id = id,
        series = SeriesRef("s", id),
        title = "Title $id",
        cover = null,
        coverBlurred = blurred,
        chapterCount = chapters,
        status = MangaStatus.Ongoing,
        rating = ContentRating.Unknown,
        novel = novel,
        sourceName = "Source",
        sourceCount = sources,
    )

/** A failure a screen shows as written. */
internal fun failure(
    message: String = "It failed",
    kind: ErrorKind = ErrorKind.Network,
    origin: String? = null,
): ScreenError = ScreenError(message, kind, origin)
