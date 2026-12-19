package moe.boundless.feature.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The content part of Settings: what is saved, and the two floors shown beside it (the Dart render test, as state). */
class SettingsContentTest {
    @Test
    fun `the screen is not loaded until the stores have been read`() =
        runSettingsTest(settle = false) {
            assertFalse(state.isLoaded)

            settle()

            assertTrue(state.isLoaded)
        }

    @Test
    fun `a fresh install shows the default actions with both floors in force`() =
        runSettingsTest {
            assertEquals(
                ContentSection(
                    unknownAction = ContentAction.Show,
                    matureAction = ContentAction.Blur,
                    restrictedAction = ContentAction.Hide,
                    matureLocked = true,
                    restrictedLocked = true,
                    showAdultSources = false,
                    canShowAdultSources = false,
                ),
                state.content,
            )
        }

    @Test
    fun `the saved actions are shown even where a floor makes them moot`() =
        runSettingsTest(
            content =
                ContentSettings(
                    unknownAction = ContentAction.Hide,
                    matureAction = ContentAction.Show,
                    restrictedAction = ContentAction.Show,
                ),
        ) {
            assertEquals(ContentAction.Hide, state.content.unknownAction)
            assertEquals(ContentAction.Show, state.content.matureAction)
            assertEquals(ContentAction.Show, state.content.restrictedAction)
            assertTrue(state.content.matureLocked)
            assertTrue(state.content.restrictedLocked)
        }

    @Test
    fun `signing in lifts the mature floor only`() =
        runSettingsTest {
            account.set(true)
            settle()

            assertFalse(state.content.matureLocked)
            assertTrue(state.content.restrictedLocked)
            assertFalse(state.content.canShowAdultSources)
        }

    @Test
    fun `signing out puts the mature floor back`() =
        runSettingsTest(signedIn = true) {
            assertFalse(state.content.matureLocked)

            account.set(false)
            settle()

            assertTrue(state.content.matureLocked)
        }

    @Test
    fun `unlocking restricted content lifts the restricted floor and offers the adult sources switch`() =
        runSettingsTest {
            content.setUnrestrictedUnlocked(true)
            settle()

            assertFalse(state.content.restrictedLocked)
            assertTrue(state.content.canShowAdultSources)
            assertTrue(state.content.matureLocked)
        }

    @Test
    fun `locking restricted content again puts its floor back`() =
        runSettingsTest(content = ContentSettings(unrestrictedUnlocked = true)) {
            assertFalse(state.content.restrictedLocked)

            content.setUnrestrictedUnlocked(false)
            settle()

            assertTrue(state.content.restrictedLocked)
            assertFalse(state.content.canShowAdultSources)
        }

    @Test
    fun `the adult sources choice shows as saved while the switch is unavailable`() =
        runSettingsTest(content = ContentSettings(showAdultSources = true)) {
            assertTrue(state.content.showAdultSources)
            assertFalse(state.content.canShowAdultSources)
        }

    @Test
    fun `a signed in reader with restricted content unlocked has no floor`() =
        runSettingsTest(content = ContentSettings(unrestrictedUnlocked = true, showAdultSources = true), signedIn = true) {
            assertFalse(state.content.matureLocked)
            assertFalse(state.content.restrictedLocked)
            assertTrue(state.content.canShowAdultSources)
            assertTrue(state.content.showAdultSources)
        }

    @Test
    fun `a change made elsewhere shows at once`() =
        runSettingsTest {
            content.setAction(ContentRating.Mature, ContentAction.Hide)
            settle()

            assertEquals(ContentAction.Hide, state.content.matureAction)
        }

    @Test
    fun `the sources section starts with the update on launch switch as saved`() =
        runSettingsTest(autoUpdate = false) {
            assertFalse(state.sources.autoUpdateOnLaunch)
            assertFalse(state.sources.isClearingLogins)
            assertNull(state.message)
        }

    @Test
    fun `the first load is traced`() =
        runSettingsTest(settle = false) {
            assertEquals(listOf("begin screen.settings.load"), tracer.events)

            settle()

            assertEquals(listOf("begin screen.settings.load", "end screen.settings.load"), tracer.events)
        }

    @Test
    fun `leaving before the first state still ends the span`() =
        runSettingsTest(settle = false) {
            leave()

            assertEquals(listOf("begin screen.settings.load", "end screen.settings.load"), tracer.events)
        }

    @Test
    fun `the span ends once however many states follow`() =
        runSettingsTest {
            content.setShowAdultSources(true)
            settle()
            leave()

            assertEquals(listOf("begin screen.settings.load", "end screen.settings.load"), tracer.events)
        }
}
