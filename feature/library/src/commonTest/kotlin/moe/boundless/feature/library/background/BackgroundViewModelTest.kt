package moe.boundless.feature.library.background

import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.FakeContentAccess
import moe.boundless.data.testing.FakeLibrary
import moe.boundless.feature.library.screen.entry
import moe.boundless.feature.library.screen.host
import moe.boundless.feature.library.screen.runScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundViewModelTest {
    private fun cover(id: String): String = "https://cdn.example.com/$id.jpg"

    private class Rig(
        val library: FakeLibrary = FakeLibrary(),
        val access: FakeContentAccess = FakeContentAccess(),
        val preferences: FakeAppearancePreferences = FakeAppearancePreferences(),
        val store: ViewModelStore = ViewModelStore(),
    ) {
        val model: BackgroundViewModel =
            store.host { BackgroundViewModel(preferences, LibraryArtwork(library, access)) }
    }

    @Test
    fun theStateIsLoadedWithTheStockChoicesAndNoArtworkForAnEmptyLibrary() =
        runScreenTest {
            val rig = Rig()
            advanceUntilIdle()

            val state = rig.model.state.value
            assertTrue(state.isLoaded)
            assertEquals(BackgroundStyle.Standard, state.style)
            assertEquals(60, state.opacity)
            assertEquals(100, state.overlay)
            assertEquals(35, state.blur)
            assertNull(state.artwork)
            assertFalse(state.showsArtwork)
        }

    @Test
    fun theLatestAddedSourcePicksTheNewestTitleTheRulesAllow() =
        runScreenTest {
            val library = FakeLibrary()
            library.seed(entry("old"), added = 100)
            library.seed(entry("new"), added = 300)
            library.seed(entry("mature", rating = ContentRating.Mature), added = 900)
            val rig = Rig(library = library, preferences = FakeAppearancePreferences(initialSource(ArtworkSource.LastAdded)))
            rig.access.unlockEverything()
            advanceUntilIdle()

            assertEquals(
                cover("new"),
                rig.model.state.value.artwork
                    ?.url,
                "a Mature title is never the background",
            )
        }

    @Test
    fun theLastReadSourcePicksTheTitleReadMostRecentlyAndIgnoresOnesNeverRead() =
        runScreenTest {
            val library = FakeLibrary()
            library.seed(entry("never"), added = 500)
            library.seed(entry("early"), added = 100, lastRead = 1_000)
            library.seed(entry("late"), added = 200, lastRead = 5_000)
            val rig = Rig(library = library, preferences = FakeAppearancePreferences(styled()))
            advanceUntilIdle()

            assertEquals(
                cover("late"),
                rig.model.state.value.artwork
                    ?.url,
            )
        }

    @Test
    fun aTitleTheRulesBlurIsNotUsed() =
        runScreenTest {
            val library = FakeLibrary()
            library.seed(entry("blurred", rating = ContentRating.Unknown), added = 100, lastRead = 100)
            val access = FakeContentAccess(ContentRules(ContentSettings(unknownAction = ContentAction.Blur)))
            val rig = Rig(library = library, access = access, preferences = FakeAppearancePreferences(styled()))
            advanceUntilIdle()

            assertNull(rig.model.state.value.artwork)
        }

    @Test
    fun eachEventStoresOneSettingAndTheLevelsSnapToStepsOfFive() =
        runScreenTest {
            val rig = Rig()
            advanceUntilIdle()

            rig.model.onEvent(BackgroundEvent.SetStyle(BackgroundStyle.Gallery))
            rig.model.onEvent(BackgroundEvent.SetSource(ArtworkSource.LastUpdated))
            rig.model.onEvent(BackgroundEvent.SetOpacity(62))
            rig.model.onEvent(BackgroundEvent.SetOverlay(18))
            rig.model.onEvent(BackgroundEvent.SetBlur(100))
            advanceUntilIdle()

            val stored = rig.preferences.current
            assertEquals(BackgroundStyle.Gallery, stored.backgroundStyle)
            assertEquals(ArtworkSource.LastUpdated, stored.artworkSource)
            assertEquals(60, stored.artworkOpacity)
            assertEquals(20, stored.artworkOverlay)
            assertEquals(100, stored.artworkBlur)
            assertEquals(BackgroundStyle.Gallery, rig.model.state.value.style)
        }

    @Test
    fun restoreDefaultsPutsEverythingBack() =
        runScreenTest {
            val rig = Rig()
            rig.model.onEvent(BackgroundEvent.SetStyle(BackgroundStyle.Blurred))
            rig.model.onEvent(BackgroundEvent.SetBlur(80))
            advanceUntilIdle()

            rig.model.onEvent(BackgroundEvent.RestoreDefaults)
            advanceUntilIdle()

            val stored = rig.preferences.current
            assertEquals(BackgroundStyle.Standard, stored.backgroundStyle)
            assertEquals(35, stored.artworkBlur)
        }

    @Test
    fun theLibraryIsNotAskedForArtworkWhileTheStyleIsThePlainPage() =
        runScreenTest {
            val library = FakeLibrary()
            library.seed(entry("a"), added = 100, lastRead = 100)
            val rig = Rig(library = library)
            advanceUntilIdle()
            assertEquals(0, library.pageCalls)

            library.seed(entry("b"), added = 200, lastRead = 200)
            advanceUntilIdle()
            assertEquals(0, library.pageCalls)
            assertNull(rig.model.state.value.artwork)

            rig.model.onEvent(BackgroundEvent.SetStyle(BackgroundStyle.Gallery))
            advanceUntilIdle()
            assertEquals(
                cover("b"),
                rig.model.state.value.artwork
                    ?.url,
            )
        }

    @Test
    fun aBurstOfLibraryWritesPicksTheArtworkOnceAfterIt() =
        runScreenTest {
            val library = FakeLibrary()
            library.seed(entry("a"), added = 100, lastRead = 100)
            val rig = Rig(library = library, preferences = FakeAppearancePreferences(styled()))
            advanceUntilIdle()
            val first = library.pageCalls

            repeat(10) {
                library.seed(entry("n$it"), added = 200L + it, lastRead = 200L + it)
                advanceTimeBy(100)
            }
            advanceUntilIdle()

            assertEquals(first + 1, library.pageCalls)
            assertEquals(
                cover("n9"),
                rig.model.state.value.artwork
                    ?.url,
            )
        }

    private fun initialSource(source: ArtworkSource) = styled().copy(artworkSource = source)

    private fun styled() =
        moe.boundless.core.model.design
            .AppearanceSettings(backgroundStyle = BackgroundStyle.Blurred)
}
