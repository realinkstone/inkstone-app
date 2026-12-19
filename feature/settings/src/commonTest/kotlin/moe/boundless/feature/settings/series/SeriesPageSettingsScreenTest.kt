package moe.boundless.feature.settings.series

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.series.SeriesBannerLook
import moe.boundless.core.model.series.SeriesBannerPreset
import moe.boundless.core.model.series.SeriesBannerRange
import moe.boundless.core.model.series.SeriesDefaultPane
import moe.boundless.core.model.series.SeriesPageSettings
import moe.boundless.data.testing.FakeChapterListPreferences
import moe.boundless.data.testing.FakeSeriesPagePreferences
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeriesPageSettingsScreenTest {
    private fun model(
        store: ViewModelStore,
        prefs: FakeSeriesPagePreferences,
        chapters: FakeChapterListPreferences = FakeChapterListPreferences(),
    ): SeriesPageViewModel {
        val factory = viewModelFactory { addInitializer(SeriesPageViewModel::class) { SeriesPageViewModel(prefs, chapters) } }
        return ViewModelProvider.create(store, factory)[SeriesPageViewModel::class]
    }

    @Test
    fun `the page opens with the Flutter defaults and no banner options`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = model(store, FakeSeriesPagePreferences())
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertFalse(state.showsBannerOptions)
            assertFalse(state.advancedOpen)
            assertEquals(SeriesBannerPreset.Balanced, state.preset)
            assertFalse(state.synopsisShown)
            store.clear()
        }

    @Test
    fun `the synopsis switch reads what the platform does until the reader chooses`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeSeriesPagePreferences(expandsSynopsisByDefault = true)
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.synopsisShown)

            vm.onEvent(SeriesPageEvent.SetSynopsisExpanded(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.synopsisShown)
            assertEquals(false, prefs.current().synopsisExpandedByDefault)
            store.clear()
        }

    @Test
    fun `a tap on an Info card opens it by default and the switch turns that off and on`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeSeriesPagePreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.settings.tapToExpandInfo)

            vm.onEvent(SeriesPageEvent.SetTapToExpandInfo(false))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.settings.tapToExpandInfo)
            assertEquals(false, prefs.current().tapToExpandInfo)

            vm.onEvent(SeriesPageEvent.SetTapToExpandInfo(true))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.settings.tapToExpandInfo)
            store.clear()
        }

    @Test
    fun `the banner options follow the banner switch and the scroll switch is for Half only`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = model(store, FakeSeriesPagePreferences())
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SeriesPageEvent.SetBannerEnabled(true))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.showsBannerOptions)
            assertFalse(vm.state.value.offersScrollLink)

            vm.onEvent(SeriesPageEvent.SetRange(SeriesBannerRange.Half))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.offersScrollLink)
            store.clear()
        }

    @Test
    fun `choosing an effect sets its numbers and moving a number makes it Custom`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeSeriesPagePreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SeriesPageEvent.SetPreset(SeriesBannerPreset.Soft))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(SeriesBannerLook(60, 100, 85), prefs.current().bannerLook)
            assertEquals(SeriesBannerPreset.Soft, vm.state.value.preset)

            vm.onEvent(SeriesPageEvent.SetLook(SeriesBannerLook(61, 100, 85)))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(SeriesBannerPreset.Custom, vm.state.value.preset)

            vm.onEvent(SeriesPageEvent.SetPreset(SeriesBannerPreset.Custom))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(SeriesBannerLook(61, 100, 85), prefs.current().bannerLook)

            vm.onEvent(SeriesPageEvent.RestoreBalanced)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(SeriesBannerPreset.Balanced, vm.state.value.preset)
            store.clear()
        }

    @Test
    fun `a number is held to 0 to 100`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeSeriesPagePreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SeriesPageEvent.SetLook(SeriesBannerLook(blur = 400, transition = -5, topOpacity = 50)))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(SeriesBannerLook(100, 0, 50), prefs.current().bannerLook)
            store.clear()
        }

    @Test
    fun `Advanced starts open when the numbers match no effect and opens and closes by tap`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val custom = SeriesPageSettings(bannerLook = SeriesBannerLook(7, 8, 9))
            val vm = model(store, FakeSeriesPagePreferences(custom))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.advancedOpen)

            vm.onEvent(SeriesPageEvent.ToggleAdvanced)
            assertFalse(vm.state.value.advancedOpen)

            // A later write does not fold it open again.
            vm.onEvent(SeriesPageEvent.SetLook(SeriesBannerLook(1, 2, 3)))
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.advancedOpen)
            store.clear()
        }

    @Test
    fun `the page a series opens on is stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = FakeSeriesPagePreferences()
            val vm = model(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(SeriesPageEvent.SetDefaultPane(SeriesDefaultPane.Last))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(SeriesDefaultPane.Last, prefs.current().defaultPane)
            store.clear()
        }

    @Test
    fun `the chapter list choices are shared with the series pages and stored as they are made`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val chapters = FakeChapterListPreferences()
            val vm = model(store, FakeSeriesPagePreferences(), chapters)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.chapters.newestFirst)
            assertFalse(vm.state.value.chapters.mergeDuplicates)

            vm.onEvent(SeriesPageEvent.SetChaptersMergeDuplicates(true))
            vm.onEvent(SeriesPageEvent.SetChaptersHideRead(true))
            vm.onEvent(SeriesPageEvent.SetChaptersNewestFirst(false))
            dispatcher.scheduler.advanceUntilIdle()

            val saved = vm.state.value.chapters
            assertTrue(saved.mergeDuplicates)
            assertTrue(saved.hideRead)
            assertFalse(saved.newestFirst)
            store.clear()
        }
}
