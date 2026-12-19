package moe.boundless.feature.settings.cards

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.library.CardProgressStyle
import moe.boundless.core.model.library.ContinueRailStyle
import moe.boundless.core.model.library.LibraryDisplayMode
import moe.boundless.core.model.library.LibraryGridDensity
import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.core.model.library.LibrarySettings
import moe.boundless.core.model.library.PosterBadgeCorner
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class StoredLibrary(
    initial: LibrarySettings = LibrarySettings(),
) : LibraryPreferences {
    val value = MutableStateFlow(initial)
    override val settings: Flow<LibrarySettings> = value

    override suspend fun update(change: (LibrarySettings) -> LibrarySettings) {
        value.value = change(value.value)
    }
}

class CardSettingsTest {
    private fun badges(
        store: ViewModelStore,
        prefs: StoredLibrary,
    ): CardBadgesViewModel {
        val factory = viewModelFactory { addInitializer(CardBadgesViewModel::class) { CardBadgesViewModel(prefs) } }
        return ViewModelProvider.create(store, factory)[CardBadgesViewModel::class]
    }

    private fun cards(
        store: ViewModelStore,
        prefs: StoredLibrary,
    ): LibraryCardsViewModel {
        val factory = viewModelFactory { addInitializer(LibraryCardsViewModel::class) { LibraryCardsViewModel(prefs) } }
        return ViewModelProvider.create(store, factory)[LibraryCardsViewModel::class]
    }

    @Test
    fun `the badge page shows what is stored`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary(LibrarySettings(showExtraCardInfo = true))
            val vm = badges(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertTrue(state.showExtraCardInfo)
            assertEquals(PosterBadgeKind.entries - PosterBadgeKind.Pinned, state.switchKinds)
            assertEquals(PosterBadgeKind.entries, state.cornerKinds)
            store.clear()
        }

    @Test
    fun `a switch is stored by kind`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary()
            val vm = badges(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(CardBadgesEvent.SetBadge(PosterBadgeKind.TrackerScore, true))
            vm.onEvent(CardBadgesEvent.SetBadge(PosterBadgeKind.InLibrary, false))
            dispatcher.scheduler.advanceUntilIdle()

            val badges = prefs.value.value.badges
            assertTrue(badges.trackerScore)
            assertFalse(badges.inLibrary)
            assertTrue(vm.state.value.badges.trackerScore)
            store.clear()
        }

    @Test
    fun `a corner is moved and reset`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary()
            val vm = badges(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(CardBadgesEvent.SetCorner(PosterBadgeKind.Source, PosterBadgeCorner.TopLeft))
            vm.onEvent(CardBadgesEvent.SetCorner(PosterBadgeKind.Pinned, PosterBadgeCorner.BottomRight))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(PosterBadgeCorner.TopLeft, vm.state.value.cornerOf(PosterBadgeKind.Source))
            assertTrue(vm.state.value.badges.hasCustomCorners)

            vm.onEvent(CardBadgesEvent.ResetCorners)
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.badges.hasCustomCorners)
            assertEquals(PosterBadgeCorner.BottomLeft, vm.state.value.cornerOf(PosterBadgeKind.Source))
            store.clear()
        }

    @Test
    fun `only the settings a screen draws are offered`() {
        assertTrue(LibraryCardsUiState().offersRailStyles)
        assertTrue(LibraryCardsUiState().offersBrowseSize)
        assertTrue(PosterBadgeKind.InLibrary in CardBadgesUiState().switchKinds)
    }

    @Test
    fun `the extra line has its own switch`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary()
            val vm = badges(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(CardBadgesEvent.SetExtraInfo(true))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(prefs.value.value.showExtraCardInfo)
            store.clear()
        }

    @Test
    fun `the cards page shows the layout the progress and the grid`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs =
                StoredLibrary(
                    LibrarySettings(
                        displayMode = LibraryDisplayMode.CompactGrid,
                        density = LibraryGridDensity.Large,
                        progressReadout = LibraryProgressReadout.PercentRead,
                        progressStyle = CardProgressStyle.CircularBadge,
                        browseGridScale = 1.25f,
                    ),
                )
            val vm = cards(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertEquals(LibraryDisplayMode.CompactGrid, state.displayMode)
            assertEquals(LibraryGridDensity.Large, state.density)
            assertEquals(CardProgressStyle.CircularBadge, state.progressStyle)
            assertEquals(1.25f, state.browseGridScale)
            assertTrue(state.showsProgressStyle)
            store.clear()
        }

    @Test
    fun `the progress style is only offered while a readout is on`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = cards(store, StoredLibrary())
            dispatcher.scheduler.advanceUntilIdle()
            assertFalse(vm.state.value.showsProgressStyle)

            vm.onEvent(LibraryCardsEvent.SetReadout(LibraryProgressReadout.ChaptersLeft))
            dispatcher.scheduler.advanceUntilIdle()

            assertTrue(vm.state.value.showsProgressStyle)
            store.clear()
        }

    @Test
    fun `the rail style Off is the Show Continue Reading switch and keeps the style`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary()
            val vm = cards(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ContinueRailStyle.Cards, vm.state.value.continueRail)

            vm.onEvent(LibraryCardsEvent.SetRail(ContinueRailStyle.Compact))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ContinueRailStyle.Compact, vm.state.value.continueRail)

            vm.onEvent(LibraryCardsEvent.SetRail(null))
            dispatcher.scheduler.advanceUntilIdle()
            assertNull(vm.state.value.continueRail)
            assertFalse(prefs.value.value.showContinueRail)
            assertEquals(ContinueRailStyle.Compact, vm.state.value.railStyleKept)

            vm.onEvent(LibraryCardsEvent.SetRail(ContinueRailStyle.Covers))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(prefs.value.value.showContinueRail)
            assertEquals(ContinueRailStyle.Covers, prefs.value.value.continueRailStyle)
            store.clear()
        }

    @Test
    fun `the Browse scale is held to its range`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val prefs = StoredLibrary()
            val vm = cards(store, prefs)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(LibraryCardsEvent.SetBrowseScale(9f))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(LibrarySettings.MAX_BROWSE_SCALE, prefs.value.value.browseGridScale)
            assertEquals(prefs.value.first().browseGridScale, vm.state.value.browseGridScale)
            store.clear()
        }
}
