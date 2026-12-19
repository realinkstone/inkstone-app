package moe.boundless.desktop.ui.recap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.tabs.RecapPersona
import moe.boundless.feature.library.tabs.RecapTitle
import moe.boundless.feature.library.tabs.YearCell
import moe.boundless.feature.library.tabs.YearHeat
import moe.boundless.feature.library.tabs.YearRecap
import moe.boundless.ui.app.recap.YearRecapStory
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test

/** The Year in Boundless story in Mint, page by page at phone size, into `build/ui-shots`. */
@OptIn(ExperimentalTestApi::class)
class MintRecapShotTest {
    private fun title(
        id: String,
        name: String,
        hours: Long,
    ) = RecapTitle(SeriesRef("s", id), name, null, null, hours * 3_600_000L, (hours * 3).toInt())

    private val recap =
        YearRecap(
            year = 2026,
            hasData = true,
            isSeason = true,
            totalTimeMs = 412L * 3_600_000L,
            chaptersRead = 3_120,
            titlesRead = 87,
            daysRead = 301,
            longestStreakDays = 64,
            monthsMs = listOf(20L, 25, 30, 28, 40, 55, 70, 62, 35, 30, 45, 52).map { it * 3_600_000L },
            busiestMonth = 7,
            busiestWeekday = 6,
            busiestHour = 23,
            topTitles =
                listOf(
                    title("a", "Solo Leveling", 40),
                    title("b", "Omniscient Reader", 31),
                    title("c", "The Beginning After the End", 22),
                    title("d", "Tower of God", 18),
                    title("e", "Lookism", 12),
                ),
            grid = YearHeat(List(53) { w -> List(7) { d -> YearCell(w * 7 + d, 0L, (w * 7 + d) % 5, false, w == 52 && d > 2) } }),
            persona = RecapPersona.NightOwl,
        )

    private fun pages(
        name: String,
        vararg starts: Int,
    ) = runSkikoComposeUiTest(Size(starts.size * 412f + 10f, 874f)) {
        setContent {
            MintTheme {
                Row(Modifier.fillMaxSize().background(MintColors.Ink), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    starts.forEach { page ->
                        Box(Modifier.size(402.dp, 874.dp)) {
                            YearRecapStory(recap, {}, onShare = {}, animate = false, startPage = page)
                        }
                    }
                }
            }
        }
        waitForIdle()
        shot(name)
    }

    @Test
    fun `recap first pages`() = pages("mint-recap-1", 0, 1, 2, 3)

    @Test
    fun `recap last pages`() = pages("mint-recap-2", 4, 5, 6)
}
