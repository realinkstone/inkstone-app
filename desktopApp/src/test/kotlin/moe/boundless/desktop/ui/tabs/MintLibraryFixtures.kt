package moe.boundless.desktop.ui.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryBadges
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.feature.library.ContinueCard
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.feature.library.LibraryLook
import moe.boundless.feature.library.LibraryPhase
import moe.boundless.feature.library.LibrarySelection
import moe.boundless.feature.library.LibraryTab
import moe.boundless.feature.library.LibraryTabKind
import moe.boundless.feature.library.LibraryUiState
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.library.LibraryScreen
import moe.boundless.ui.mint.MintTheme

private val Tones =
    listOf(0xFF3A4252, 0xFF55383A, 0xFF2E4A40, 0xFF4E4330, 0xFF3B3150, 0xFF2D4352, 0xFF4F2F40, 0xFF3F4B2E, 0xFF5A4636, 0xFF33414A)

/** A flat tile for a cover, a tone chosen from the reference so neighbours differ. A hidden one is drawn darker, as the blur is. */
@Composable
internal fun FakeCovers(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalCover provides { ref, blurred, modifier ->
            val tone = Color(Tones[(ref?.url?.hashCode() ?: 0).mod(Tones.size)])
            Box(modifier.background(if (blurred) Color(0xFF1B1B1D) else tone))
        },
        content = content,
    )
}

/** The Library screen the way a platform hosts it, with fake covers. */
@Composable
internal fun LibraryUnderTest(
    state: LibraryUiState,
    onEvent: (LibraryEvent) -> Unit = {},
    pullToRefresh: Boolean = false,
    onOpenBrowse: () -> Unit = {},
    onOpenLocalFiles: () -> Unit = {},
    compact: Boolean = false,
) {
    MintTheme(compactTops = compact) {
        FakeCovers {
            LibraryScreen(
                state = state,
                onEvent = onEvent,
                onOpenBrowse = onOpenBrowse,
                onOpenLocalFiles = onOpenLocalFiles,
                pullToRefresh = pullToRefresh,
                animate = false,
            )
        }
    }
}

internal object MintLibraryFixtures {
    private val titles =
        listOf(
            "The Tower Beyond",
            "Quiet Harbor",
            "Re:Zero kara Hajimeru Isekai Seikatsu Ex",
            "Frieren: Beyond Journey's End",
            "A Silent Voice",
            "Blue Period",
            "Kaiju No. 8",
            "Spy x Family",
            "Dandadan",
            "Oshi no Ko",
            "Vinland Saga",
            "Chainsaw Man",
            "Jujutsu Kaisen",
            "Mushishi",
        )

    fun card(
        index: Int,
        pinned: Boolean = false,
        blurred: Boolean = false,
    ): LibraryCard {
        val title = titles[index % titles.size]
        return LibraryCard(
            key = "src:$index",
            series = SeriesRef("src", index.toString()),
            title = title,
            sourceLabel = if (index % 3 == 0) "Anime Kai" else "Anime Hub",
            cover = ImageRef(url = "https://img.example/$index.jpg"),
            coverBlurred = blurred,
            status =
                when (index % 4) {
                    0 -> MangaStatus.Ongoing
                    1 -> MangaStatus.Completed
                    2 -> MangaStatus.Hiatus
                    else -> MangaStatus.Unknown
                },
            rating = if (index == 4) ContentRating.Mature else null,
            newChapters = if (index % 5 == 0) 3 else 0,
            unreadChapters = if (index % 2 == 0) 12 + index else 0,
            knownChapters = 24,
            readChapters = 10 + index,
            progressPermille = if (index % 3 == 1) null else 150 + index * 40,
            pinned = pinned,
            medium = null,
            downloadedChapters = if (index == 3) 8 else 0,
            trackerScore = if (index % 4 == 2) 8.4 else null,
        )
    }

    fun cards(count: Int = 14) = List(count) { card(it, pinned = it == 1) }

    fun continueCards(): List<ContinueCard> =
        List(4) { index ->
            ContinueCard(
                key = "src:$index",
                series = SeriesRef("src", index.toString()),
                title = titles[index],
                cover = ImageRef(url = "https://img.example/$index.jpg"),
                coverBlurred = false,
                progressPermille = 120 + index * 150,
                newChapters = if (index == 0) 2 else 0,
            )
        }

    fun tabs() =
        listOf(
            LibraryTab("all", LibraryTabKind.All, null, 128),
            LibraryTab("watching", LibraryTabKind.Shelf, "Reading", 40),
            LibraryTab("planned", LibraryTabKind.Shelf, "Planned", 12),
            LibraryTab("done", LibraryTabKind.Shelf, "Completed", 76),
        )

    /** A library that has loaded: the rail, 14 cards, the Continue row. */
    fun ready(
        look: LibraryLook = LibraryLook(),
        cards: List<LibraryCard> = cards(),
        selection: LibrarySelection = LibrarySelection(),
    ) = LibraryUiState(
        phase = LibraryPhase.Ready,
        tabs = tabs(),
        cards = cards,
        totalTitles = 128,
        continueReading = continueCards(),
        selection = selection,
        look = look,
    )

    /** Every badge on and a progress readout, so each mark of a cover shows. */
    fun busyLook(base: LibraryLook = LibraryLook()) =
        base.copy(
            badges = LibraryBadges(trackerScore = true, source = true),
            progressReadout = LibraryProgressReadout.PercentRead,
            showExtraCardInfo = true,
        )
}
