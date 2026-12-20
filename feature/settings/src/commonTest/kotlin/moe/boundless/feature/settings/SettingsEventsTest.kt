package moe.boundless.feature.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** One test per event of the Settings tab: the three that write a preference, the clear and the message. */
class SettingsEventsTest {
    @Test
    fun `choosing an action for each rating saves it`() =
        runSettingsTest {
            send(SettingsEvent.SetRatingAction(ContentRating.Unknown, ContentAction.Blur))
            send(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Show))
            send(SettingsEvent.SetRatingAction(ContentRating.Restricted, ContentAction.Blur))

            val saved = content.settings.first()
            assertEquals(ContentAction.Blur, saved.unknownAction)
            assertEquals(ContentAction.Show, saved.matureAction)
            assertEquals(ContentAction.Blur, saved.restrictedAction)
            assertEquals(ContentAction.Blur, state.content.unknownAction)
            assertEquals(ContentAction.Show, state.content.matureAction)
            assertEquals(ContentAction.Blur, state.content.restrictedAction)
        }

    @Test
    fun `a choice is saved and no floor shows signed out`() =
        runSettingsTest {
            send(SettingsEvent.SetRatingAction(ContentRating.Mature, ContentAction.Show))

            assertEquals(ContentAction.Show, state.content.matureAction)
            assertFalse(state.content.matureLocked)
        }

    @Test
    fun `turning the adult sources switch on saves it`() =
        runSettingsTest {
            send(SettingsEvent.SetShowAdultSources(true))

            assertTrue(content.settings.first().showAdultSources)
            assertTrue(state.content.showAdultSources)

            send(SettingsEvent.SetShowAdultSources(false))

            assertFalse(content.settings.first().showAdultSources)
            assertFalse(state.content.showAdultSources)
        }

    @Test
    fun `the adult sources switch leaves the unlock flag alone and shows no floor`() =
        runSettingsTest(content = ContentSettings(unrestrictedUnlocked = false)) {
            send(SettingsEvent.SetShowAdultSources(true))

            assertFalse(content.settings.first().unrestrictedUnlocked)
            assertFalse(state.content.restrictedLocked)
        }

    @Test
    fun `turning the update on launch switch off saves it`() =
        runSettingsTest {
            send(SettingsEvent.SetAutoUpdateOnLaunch(false))

            assertFalse(app.autoUpdateSourcesOnLaunch.first())
            assertFalse(state.sources.autoUpdateOnLaunch)

            send(SettingsEvent.SetAutoUpdateOnLaunch(true))

            assertTrue(app.autoUpdateSourcesOnLaunch.first())
            assertTrue(state.sources.autoUpdateOnLaunch)
        }

    @Test
    fun `a message clears only when its id is shown`() =
        runSettingsTest {
            send(SettingsEvent.ClearSavedLogins)
            val id = state.message!!.id

            send(SettingsEvent.MessageShown(id + 1))
            assertNotNull(state.message)

            send(SettingsEvent.MessageShown(id))
            assertNull(state.message)
        }

    @Test
    fun `clearing the saved logins forgets every session and says so`() =
        runSettingsTest {
            send(SettingsEvent.ClearSavedLogins)

            assertEquals(1, sessions.forgetAllCalls)
            assertEquals("Cleared saved logins and browser data.", state.message?.text)
            assertFalse(state.message!!.isError)
            assertFalse(state.sources.isClearingLogins)
        }

    @Test
    fun `clearing is running while the call is held open`() =
        runSettingsTest {
            sessions.forgetAllGate = CompletableDeferred()

            send(SettingsEvent.ClearSavedLogins)

            assertTrue(state.sources.isClearingLogins)
            assertNull(state.message)

            sessions.forgetAllGate?.complete(Unit)
            settle()

            assertFalse(state.sources.isClearingLogins)
            assertNotNull(state.message)
        }

    @Test
    fun `a second clear while one is running is ignored`() =
        runSettingsTest {
            sessions.forgetAllGate = CompletableDeferred()
            send(SettingsEvent.ClearSavedLogins)

            send(SettingsEvent.ClearSavedLogins)

            assertEquals(1, sessions.forgetAllCalls)
        }

    @Test
    fun `a clear that fails shows why as an error`() =
        runSettingsTest {
            sessions.forgetAllFailure = AppError.Storage("The browser could not clear its saved data.")

            send(SettingsEvent.ClearSavedLogins)

            assertEquals("The browser could not clear its saved data.", state.message?.text)
            assertTrue(state.message!!.isError)
            assertFalse(state.sources.isClearingLogins)
        }

    @Test
    fun `a clear can be tried again after it failed`() =
        runSettingsTest {
            sessions.forgetAllFailure = AppError.Storage("The browser could not clear its saved data.")
            send(SettingsEvent.ClearSavedLogins)
            sessions.forgetAllFailure = null

            send(SettingsEvent.ClearSavedLogins)

            assertEquals(2, sessions.forgetAllCalls)
            assertEquals("Cleared saved logins and browser data.", state.message?.text)
            assertFalse(state.message!!.isError)
        }

    @Test
    fun `each message gets a new id`() =
        runSettingsTest {
            send(SettingsEvent.ClearSavedLogins)
            val first = state.message!!.id

            send(SettingsEvent.ClearSavedLogins)

            assertTrue(state.message!!.id > first)
        }

    @Test
    fun `the clear finishes and shows nothing when the reader leaves while it runs`() =
        runSettingsTest {
            sessions.markLoggedIn("https://site.example")
            sessions.forgetAllGate = CompletableDeferred()
            send(SettingsEvent.ClearSavedLogins)
            assertTrue(state.sources.isClearingLogins)

            leave()
            sessions.forgetAllGate?.complete(Unit)
            settle()

            assertEquals(1, sessions.forgetAllCalls)
            assertFalse(sessions.hasSession("https://site.example").first())
            assertNull(state.message)
        }

    @Test
    fun `a failed clear shows no message when the reader left while it ran`() =
        runSettingsTest {
            sessions.forgetAllGate = CompletableDeferred()
            sessions.forgetAllFailure = AppError.Storage("The browser could not clear its saved data.")
            send(SettingsEvent.ClearSavedLogins)

            leave()
            sessions.forgetAllGate?.complete(Unit)
            settle()

            assertNull(state.message)
        }

    @Test
    fun `clearing logins leaves the preferences alone`() =
        runSettingsTest(autoUpdate = false) {
            send(SettingsEvent.SetShowAdultSources(true))

            send(SettingsEvent.ClearSavedLogins)

            assertFalse(state.sources.autoUpdateOnLaunch)
            assertTrue(state.content.showAdultSources)
        }
}
