package moe.boundless.kmp.navigation

import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.navigation.AppTab
import kotlin.test.Test
import kotlin.test.assertEquals

class FrameRateAreaTest {
    @Test
    fun `a tab is its own area and More is Settings`() {
        val areas = AppTab.entries.map { frameRateAreaOf(it, onTitle = false, onReader = false, pushedElsewhere = false) }

        assertEquals(
            listOf(
                FrameRateArea.Library,
                FrameRateArea.Browse,
                FrameRateArea.Search,
                FrameRateArea.History,
                FrameRateArea.Settings,
                // The extras: the Updates and Upcoming lists run as the Library does, Stats as a page of Settings.
                FrameRateArea.Library,
                FrameRateArea.Library,
                FrameRateArea.Settings,
                // Community is a page of rows and cards, as Settings is.
                FrameRateArea.Settings,
            ),
            areas,
        )
    }

    @Test
    fun `a title page, the reader and a pushed page beat the tab under them`() {
        assertEquals(FrameRateArea.Series, frameRateAreaOf(AppTab.Library, onTitle = true, onReader = false, pushedElsewhere = false))
        assertEquals(FrameRateArea.Reader, frameRateAreaOf(AppTab.Library, onTitle = true, onReader = true, pushedElsewhere = false))
        assertEquals(FrameRateArea.Settings, frameRateAreaOf(AppTab.Browse, onTitle = false, onReader = false, pushedElsewhere = true))
    }
}
