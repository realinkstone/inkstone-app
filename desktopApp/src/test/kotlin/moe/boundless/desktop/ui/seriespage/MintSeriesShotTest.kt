package moe.boundless.desktop.ui.seriespage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.core.model.tracking.LocalTrackStatus
import moe.boundless.core.model.tracking.TrackedEntrySnapshot
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.model.tracking.TrackerScoreFormat
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.feature.series.ChapterListState
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ResumeAction
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesHeader
import moe.boundless.feature.series.SeriesPhase
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.copies.SeriesCopy
import moe.boundless.feature.series.metadata.DetailRow
import moe.boundless.feature.series.metadata.InfoSections
import moe.boundless.feature.series.metadata.MetadataUiState
import moe.boundless.feature.series.metadata.ScoreTile
import moe.boundless.feature.series.metadata.TagChip
import moe.boundless.feature.series.sources.SourcePill
import moe.boundless.feature.series.sources.SourcesUiState
import moe.boundless.feature.tracking.screen.TrackCardEvent
import moe.boundless.feature.tracking.screen.TrackCardRow
import moe.boundless.feature.tracking.screen.TrackCardUiState
import moe.boundless.ui.app.series.SeriesExtras
import moe.boundless.ui.app.series.SeriesHostActions
import moe.boundless.ui.app.series.SeriesScreen
import moe.boundless.ui.app.series.SeriesTags
import moe.boundless.ui.app.stats.LocalCoverImage
import moe.boundless.ui.mint.MintTheme
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A real cover to look at, from a file named by MINT_SHOT_COVER; a gradient stands in without one. Never committed. */
private val shotCover =
    System.getenv("MINT_SHOT_COVER")?.let { File(it) }?.takeIf { it.isFile }?.let {
        org.jetbrains.skia.Image
            .makeFromEncoded(it.readBytes())
            .toComposeImageBitmap()
    }

/** The shared Mint title page drawn from a fixture at phone size, for a person to look at, and its main taps. */
@OptIn(ExperimentalTestApi::class)
class MintSeriesShotTest {
    private val rows =
        (12 downTo 1).map { n ->
            ChapterRow(
                id = "c$n",
                title = if (n == 12) "Chapter 12: The Tide Turns" else "Chapter $n",
                numberText = "$n",
                timeEpochMillis = n.toLong(),
                scanlator = "Aster Scans",
                volume = null,
                isRead = n < 11,
                lockedCountdown = null,
                isResume = n == 11,
                progressFraction = if (n == 11) 0.45 else 0.0,
                download =
                    when (n) {
                        12 -> ChapterDownload(DownloadStatus.Downloading, 0.6f)
                        10 -> ChapterDownload(DownloadStatus.Completed, null)
                        else -> null
                    },
                isStarred = n == 9,
            )
        }

    internal val state =
        SeriesUiState(
            phase = SeriesPhase.Ready,
            header =
                SeriesHeader(
                    title = "The Mermaid's Tale",
                    cover =
                        moe.boundless.core.images
                            .ImageRef("https://example.test/c.jpg"),
                    coverBlurred = false,
                    author = "Seo Hana",
                    synopsis =
                        "A cursed singer washes up on the shore of a kingdom at war, " +
                            "and the prince who finds her has a secret of his own. " +
                            "Neither can leave the coast before the next full moon.",
                    tags = listOf("Drama", "Fantasy", "Historical", "Romance"),
                    status = MangaStatus.Ongoing,
                    publisher = null,
                    rating = null,
                    communityRating = null,
                    sourceName = "Aster Scans",
                    medium = SourceMedium.Comics,
                ),
            chapters = ChapterListState(rows = rows, total = 12, scanlators = listOf("Aster Scans", "Moon Team"), hasDuplicates = true),
            canDownload = true,
            timeLeft = "1H 10M",
            resume = ResumeAction("c11", "Chapter 11", isContinue = true, progressFraction = 0.45),
        )

    @Test
    fun `the mint title page at phone size`() =
        runComposeUiTest {
            val events = mutableListOf<SeriesEvent>()
            setContent {
                CompositionLocalProvider(
                    LocalCoverImage provides { _, m ->
                        val picture = shotCover
                        if (picture != null) {
                            Image(picture, null, m, contentScale = ContentScale.Crop)
                        } else {
                            Box(m.background(Brush.verticalGradient(listOf(Color(0xFF9DB8E8), Color(0xFF2C4C8F), Color(0xFF101A3A)))))
                        }
                    },
                ) {
                    MintTheme {
                        Box(Modifier.size(402.dp, 874.dp)) {
                            SeriesScreen(
                                state,
                                {
                                    events += it
                                },
                                {},
                                SeriesHostActions(
                                    onOpenComments = {},
                                    onCopyLink = {},
                                ),
                                { "2D AGO" },
                                contentPadding = PaddingValues(top = 54.dp),
                            )
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-series-phone")
            onNodeWithTag(SeriesTags.CONTINUE).performClick()
            onNodeWithText("CHAPTERS").performClick()
            waitForIdle()
            onNodeWithTag(SeriesTags.LIST).performScrollToIndex(4)
            waitForIdle()
            shot("mint-series-phone-chapters")
            onAllNodesWithTag(SeriesTags.CHAPTER)[2].performTouchInput { longClick() }
            onAllNodesWithTag(SeriesTags.CHAPTER)[3].performClick()
            waitForIdle()
            shot("mint-series-phone-picked")
            onNodeWithText("READ UP TO HERE").assertDoesNotExist()
            onNodeWithText("CANCEL").performClick()
            onNodeWithTag(SeriesTags.LIST).performScrollToIndex(3)
            waitForIdle()
            onNodeWithText("FILTER").performClick()
            waitForIdle()
            shot("mint-series-phone-filter")
            onNodeWithText("Hide read chapters").performClick()
            assertTrue(SeriesEvent.SetHideRead(true) in events)
            assertTrue(events.any { it is SeriesEvent.SetChaptersRead }.not())
            onNodeWithText("DONE").performClick()
            waitForIdle()
            onNodeWithTag(SeriesTags.LIST).performScrollToIndex(0)
            onNodeWithContentDescription("More").assertExists()
            onNodeWithTag(SeriesTags.MORE).performClick()
            waitForIdle()
            shot("mint-series-phone-menu")
            onNodeWithText("Refresh").performClick()
            assertTrue(SeriesEvent.Refresh in events)
            assertEquals(SeriesEvent.Resume, events.first())
            assertEquals(SeriesEvent.PaneShown(1), events[1])
        }

    internal val extras: SeriesExtras
        get() {
            val owner = SeriesRef("aster", "m1")
            return SeriesExtras(
                track =
                    TrackCardUiState(
                        signedIn = true,
                        rows =
                            listOf(
                                TrackCardRow(
                                    TrackerId.AniList,
                                    false,
                                    "1",
                                    "https://anilist.co/manga/1",
                                    TrackedEntrySnapshot("1", true, 0, status = LocalTrackStatus.Reading, progress = 10, score = 84),
                                    TrackerScoreFormat.of(TrackerId.AniList),
                                ),
                                TrackCardRow(TrackerId.MyAnimeList, false, null, null, null, TrackerScoreFormat.of(TrackerId.MyAnimeList)),
                            ),
                    ),
                onTrack = { trackEvents += it },
                about =
                    MetadataUiState(
                        sections =
                            InfoSections(
                                scores =
                                    listOf(
                                        ScoreTile("AniList", "84", "/ 100", "12,408 ratings"),
                                        ScoreTile("MangaUpdates", "8.1", "/ 10", "903 ratings"),
                                    ),
                                ranks = listOf("#212 highest rated"),
                                details =
                                    listOf(
                                        DetailRow("Type", "Manhwa"),
                                        DetailRow("Published", "Mar 2021 to Jan 2024"),
                                        DetailRow("Story", "Seo Hana"),
                                    ),
                                altTitles = listOf("인어 이야기", "Ningyo no Monogatari"),
                                tags =
                                    listOf(
                                        TagChip("Royalty", false, false),
                                        TagChip("Curses", false, false),
                                        TagChip("Slow burn", false, false),
                                    ),
                                hasSpoilerTags = true,
                                credits = "AniList and MangaUpdates",
                                pageUrl = null,
                                provider = "AniList",
                                links = emptyList(),
                            ),
                    ),
                sources =
                    SourcesUiState(
                        isLoaded = true,
                        owner = owner,
                        pills =
                            listOf(
                                SourcePill(owner, "Aster Scans", isCurrent = true, isOwner = true, isAvailable = true),
                                SourcePill(SeriesRef("tide", "t9"), "Tide Comics", isCurrent = false, isOwner = false, isAvailable = true),
                            ),
                    ),
                copies =
                    SeriesCopiesUiState(
                        isLoaded = true,
                        found = true,
                        copies = listOf(SeriesCopy(SeriesRef("moon", "x"), "Moon Library", "en", 48, "The Mermaid's Tale", true)),
                    ),
                onCopies = { copyEvents += it },
            )
        }

    private val trackEvents = mutableListOf<TrackCardEvent>()
    private val copyEvents = mutableListOf<SeriesCopiesEvent>()

    @Test
    fun `the info page with tracking, scores and other sources`() =
        runComposeUiTest {
            setContent {
                CompositionLocalProvider(LocalCoverImage provides { _, m -> Box(m.background(Color(0xFF2C4C8F))) }) {
                    MintTheme {
                        Box(Modifier.size(402.dp, 760.dp)) {
                            SeriesScreen(
                                state,
                                {},
                                {},
                                SeriesHostActions(),
                                { "2D AGO" },
                                extras = extras,
                                contentPadding = PaddingValues(top = 54.dp),
                            )
                        }
                    }
                }
            }
            waitForIdle()
            val list = onNodeWithTag(SeriesTags.LIST)
            list.performScrollToNode(hasText("MyAnimeList"))
            waitForIdle()
            shot("mint-series-info-tracking")
            onNodeWithText("AniList").performClick()
            assertEquals(TrackCardEvent.OpenEditor(TrackerId.AniList), trackEvents.last())
            onNodeWithText("MyAnimeList").performClick()
            assertEquals(TrackCardEvent.OpenSearch(TrackerId.MyAnimeList, "The Mermaid's Tale"), trackEvents.last())
            list.performScrollToNode(hasText("Moon Library"))
            waitForIdle()
            shot("mint-series-info-sources")
            onNodeWithText("Moon Library").performClick()
            list.performScrollToNode(hasText("FROM ANILIST AND MANGAUPDATES"))
            waitForIdle()
            shot("mint-series-info-about")
            assertTrue(copyEvents.last() is SeriesCopiesEvent.OpenCopy)
        }
}
