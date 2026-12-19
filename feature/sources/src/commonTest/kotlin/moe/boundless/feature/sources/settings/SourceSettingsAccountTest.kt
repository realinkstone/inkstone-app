package moe.boundless.feature.sources.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account row: when it shows, whether it can log in, and the login and clear actions with their busy flag. */
class SourceSettingsAccountTest {
    private fun runAccount(
        website: String? = SITE,
        block: suspend SourceSettingsFixture.() -> Unit,
    ) = runSourceSettingsTest(source = settingsSource(website = website), block = block)

    @Test
    fun `a source with an https website has an account row`() =
        runAccount {
            val account = assertNotNull(state.account)

            assertEquals(SITE, account.website)
            assertFalse(account.loggedIn)
            assertFalse(account.busy)
        }

    @Test
    fun `a source with an http website has an account row`() =
        runAccount(website = "http://site.example") {
            assertEquals("http://site.example", state.account?.website)
        }

    @Test
    fun `a source with no website has no account row`() =
        runAccount(website = null) {
            assertNull(state.account)
        }

    @Test
    fun `a website that is not an http address has no account row`() =
        runSourceSettingsTest {
            for (website in listOf("ftp://site.example", "site.example", "javascript:alert(1)", "")) {
                installed.add(settingsSource(website = website))
                settle()

                assertNull(state.account, "website $website")
            }
        }

    @Test
    fun `the login button is offered only once a web view host exists`() =
        runAccount {
            assertFalse(state.account!!.canLogIn)

            webViews.host = realWebViewHost
            installed.setEnabled(SOURCE_ID, false)
            settle()

            assertTrue(state.account!!.canLogIn)
        }

    @Test
    fun `a saved session shows as logged in`() =
        runAccount {
            sessions.markLoggedIn(SITE)
            settle()

            assertTrue(state.account!!.loggedIn)
        }

    @Test
    fun `an existing session shows as logged in when the screen opens`() =
        runSourceSettingsTest(source = settingsSource(website = SITE), settle = false) {
            sessions.markLoggedIn(SITE)
            settle()

            assertTrue(state.account!!.loggedIn)
        }

    @Test
    fun `a session for another site does not count`() =
        runAccount {
            sessions.markLoggedIn("https://other.example")
            settle()

            assertFalse(state.account!!.loggedIn)
        }

    @Test
    fun `logging in saves the session and says nothing`() =
        runAccount {
            webViews.host = realWebViewHost

            send(SourceSettingsEvent.LogIn)

            assertEquals(listOf(SITE), sessions.logIns)
            assertTrue(state.account!!.loggedIn)
            assertFalse(state.account!!.busy)
            assertNull(state.message)
        }

    @Test
    fun `backing out of the login says no login was saved`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInResult = Outcome.Success(false)

            send(SourceSettingsEvent.LogIn)

            assertEquals("No login saved.", state.message?.text)
            assertFalse(state.message!!.isError)
            assertFalse(state.account!!.loggedIn)
        }

    @Test
    fun `a login that cannot be kept says it will not survive a relaunch`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInResult = Outcome.Failure(AppError.Storage("Could not keep the session. The device storage may be full."))

            send(SourceSettingsEvent.LogIn)

            val message = assertNotNull(state.message)
            assertTrue("will not survive a relaunch" in message.text)
            assertTrue("Could not keep the session." in message.text)
            assertTrue(message.isError)
            assertFalse(state.account!!.busy)
        }

    @Test
    fun `another login failure shows its text as written`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInResult = Outcome.Failure(AppError.InvalidInput("Only http and https addresses can be logged in to."))

            send(SourceSettingsEvent.LogIn)

            assertEquals("Only http and https addresses can be logged in to.", state.message?.text)
            assertTrue(state.message!!.isError)
        }

    @Test
    fun `a login is not started when no web view host exists`() =
        runAccount {
            send(SourceSettingsEvent.LogIn)

            assertEquals(emptyList(), sessions.logIns)
            assertNull(state.message)
        }

    @Test
    fun `a login is not started for a source with no account row`() =
        runAccount(website = null) {
            webViews.host = realWebViewHost

            send(SourceSettingsEvent.LogIn)
            send(SourceSettingsEvent.ClearSavedLogin)

            assertEquals(emptyList(), sessions.logIns)
            assertEquals(emptyList(), sessions.forgets)
        }

    @Test
    fun `the account is busy while a login is held open`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInGate = CompletableDeferred()

            send(SourceSettingsEvent.LogIn)

            assertTrue(state.account!!.busy)
            assertEquals(listOf(SITE), sessions.logIns)

            sessions.logInGate?.complete(Unit)
            settle()

            assertFalse(state.account!!.busy)
            assertTrue(state.account!!.loggedIn)
        }

    @Test
    fun `a second login while one is running is ignored`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInGate = CompletableDeferred()
            send(SourceSettingsEvent.LogIn)

            send(SourceSettingsEvent.LogIn)
            send(SourceSettingsEvent.ClearSavedLogin)

            assertEquals(1, sessions.logIns.size)
            assertEquals(emptyList(), sessions.forgets)
        }

    @Test
    fun `clearing the saved login forgets the session of the website`() =
        runAccount {
            sessions.markLoggedIn(SITE)
            settle()

            send(SourceSettingsEvent.ClearSavedLogin)

            assertEquals(listOf(SITE), sessions.forgets)
            assertFalse(state.account!!.loggedIn)
            assertNull(state.message)
        }

    @Test
    fun `the account is busy while a clear is held open`() =
        runAccount {
            sessions.markLoggedIn(SITE)
            sessions.forgetGate = CompletableDeferred()
            settle()

            send(SourceSettingsEvent.ClearSavedLogin)

            assertTrue(state.account!!.busy)
            assertTrue(state.account!!.loggedIn)

            sessions.forgetGate?.complete(Unit)
            settle()

            assertFalse(state.account!!.busy)
            assertFalse(state.account!!.loggedIn)
        }

    @Test
    fun `a clear that fails shows why and the login stays saved`() =
        runAccount {
            sessions.markLoggedIn(SITE)
            sessions.forgetFailure = AppError.Storage("Could not forget the session.")
            settle()

            send(SourceSettingsEvent.ClearSavedLogin)

            assertEquals("Could not forget the session.", state.message?.text)
            assertTrue(state.message!!.isError)
            assertTrue(state.account!!.loggedIn)
            assertFalse(state.account!!.busy)
        }

    @Test
    fun `a login finishes and shows nothing when the reader leaves while it runs`() =
        runAccount {
            webViews.host = realWebViewHost
            sessions.logInGate = CompletableDeferred()
            sessions.logInResult = Outcome.Failure(AppError.Storage("Could not keep the session."))
            send(SourceSettingsEvent.LogIn)

            leave()
            sessions.logInGate?.complete(Unit)
            settle()

            assertNull(state.message)
        }

    @Test
    fun `a clear finishes and shows nothing when the reader leaves while it runs`() =
        runAccount {
            sessions.markLoggedIn(SITE)
            sessions.forgetGate = CompletableDeferred()
            sessions.forgetFailure = null
            settle()
            send(SourceSettingsEvent.ClearSavedLogin)

            leave()
            sessions.forgetGate?.complete(Unit)
            settle()

            assertEquals(listOf(SITE), sessions.forgets)
            assertFalse(sessions.hasSession(SITE).first())
            assertNull(state.message)
        }
}
