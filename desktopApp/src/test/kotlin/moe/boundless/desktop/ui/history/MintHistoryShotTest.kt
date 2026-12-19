package moe.boundless.desktop.ui.history

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.history.HistoryFacetCounts
import moe.boundless.feature.history.HistoryPhase
import moe.boundless.feature.history.HistoryRow
import moe.boundless.feature.history.HistorySection
import moe.boundless.feature.history.HistorySourcePill
import moe.boundless.feature.history.HistoryUiState
import moe.boundless.feature.history.RecencyBucket
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.history.HistoryScreen
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.Image as SkiaImage

/** The Mint History at phone size, full and empty, into `build/ui-shots`. A cover at `MINT_ART` stands in for every title. */
@OptIn(ExperimentalTestApi::class)
class MintHistoryShotTest {
    private fun row(
        n: Int,
        title: String,
        chapter: String,
        permille: Int,
        inLibrary: Boolean = true,
        others: Int = 0,
    ) = HistoryRow(
        key = "k$n",
        series = SeriesRef("src", "m$n"),
        title = title,
        sourceLabel = "Asura Scans",
        cover = ImageRef(url = "x$n"),
        chapterId = "c$n",
        chapterLabel = chapter,
        timestampEpochMillis = 0L,
        progressPermille = permille,
        isNovel = false,
        inLibrary = inLibrary,
        otherChapterCount = others,
    )

    private val full =
        HistoryUiState(
            phase = HistoryPhase.Ready,
            titleCount = 42,
            sections =
                listOf(
                    HistorySection(
                        RecencyBucket.Today,
                        listOf(
                            row(1, "The Tower Beyond", "Chapter 128", 640, others = 6),
                            row(2, "Solo Max Level Newbie", "Chapter 201", 1000, others = 12),
                            row(3, "Return of the Mount Hua Sect", "Chapter 77", 310, inLibrary = false),
                        ),
                    ),
                    HistorySection(
                        RecencyBucket.Yesterday,
                        listOf(row(4, "Omniscient Reader", "Chapter 54", 880, others = 2), row(5, "The Mermaid's Tale", "Chapter 9", 120)),
                    ),
                ),
            facetCounts = HistoryFacetCounts(inLibrary = 30, notInLibrary = 12, downloaded = 4, comics = 38, novels = 4),
            sourcePills = listOf(HistorySourcePill("a", "Asura Scans", 20), HistorySourcePill("b", "MangaDex", 22)),
        )

    @Test
    fun `history full and empty`() =
        runSkikoComposeUiTest(Size(844f, 874f)) {
            val art =
                System
                    .getenv("MINT_ART")
                    ?.let(::File)
                    ?.takeIf { it.exists() }
                    ?.readBytes()
            val bitmap = art?.let { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }
            setContent {
                MintTheme {
                    CompositionLocalProvider(
                        LocalCover provides { _, _, modifier ->
                            Box(modifier.background(MintColors.Surface)) {
                                if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                        },
                    ) {
                        Row(
                            Modifier.fillMaxSize().background(MintColors.Ink).padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            Box(Modifier.size(402.dp, 854.dp)) {
                                HistoryScreen(full, {}, null, contentPadding = PaddingValues(top = 54.dp, bottom = 90.dp), animate = false)
                            }
                            Box(Modifier.size(402.dp, 854.dp)) {
                                HistoryScreen(
                                    HistoryUiState(phase = HistoryPhase.Ready),
                                    {},
                                    null,
                                    contentPadding = PaddingValues(top = 54.dp, bottom = 90.dp),
                                    animate = false,
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()
            shot("mint-history")
        }
}
