package moe.boundless.feature.settings

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The content part of Settings: what is saved. Inkstone has no floors, so none is ever shown beside it. */
class SettingsContentTest {
    @Test
    fun `the screen is not loaded until the stores have been read`() =
        runSettingsTest(settle = false) {
            assertFalse(state.isLoaded)

            settle()

            assertTrue(state.isLoaded)
        }

    @Test
    fun `a fresh install shows the default actions with no floor`() =
        runSettingsTest {
            assertEquals(
                ContentSection(
                    unknownAction = ContentAction.Show,
                    matureAction = ContentAction.Blur,
                    restrictedAction = ContentAction.Hide,
                    matureLocked = false,
                    restrictedLocked = false,
                    showAdultSources = false,
                    canShowAdultSources = true,
                ),
                state.content,
            )
        }

    @Test
    fun `the saved actions are shown as saved`() =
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
            assertFalse(state.content.matureLocked)
            assertFalse(state.content.restrictedLocked)
        }

    @Test
    fun `signing in or out changes nothing in the content section`() =
        runSettingsTest {
            val before = state.content

            account.set(true)
            settle()
            assertEquals(before, state.content)

            account.set(false)
            settle()
            assertEquals(before, state.content)
        }

    @Test
    fun `the unlock flag shows no restricted floor either way`() =
        runSettingsTest(content = ContentSettings(unrestrictedUnlocked = false)) {
            assertFalse(state.content.restrictedLocked)
            assertTrue(state.content.canShowAdultSources)

            content.setUnrestrictedUnlocked(true)
            settle()

            assertFalse(state.content.restrictedLocked)
            assertTrue(state.content.canShowAdultSources)
        }

    @Test
    fun `the adult sources choice shows as saved and the switch is always available`() =
        runSettingsTest(content = ContentSettings(showAdultSources = true)) {
            assertTrue(state.content.showAdultSources)
            assertTrue(state.content.canShowAdultSources)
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
