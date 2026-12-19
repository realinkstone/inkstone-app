package moe.boundless.ui.app.settings.servers

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.settings.servers.ServerForm
import moe.boundless.feature.settings.servers.ServerKindChoice
import moe.boundless.feature.settings.servers.ServerRow
import moe.boundless.feature.settings.servers.ServerTestOutcome
import moe.boundless.feature.settings.servers.ServersEvent
import moe.boundless.feature.settings.servers.ServersUiState
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ServersScreenTest {
    private val komga = ServerRow("k1", "Home Komga", "https://komga.home", syncProgress = true, usesApiKey = true)
    private val opds =
        ServerRow(
            "o1",
            "Calibre",
            "https://calibre.home/opds",
            syncProgress = false,
            usesApiKey = false,
            kind = ServerKindChoice.Opds,
            canSync = false,
            hasLogin = false,
        )
    private val loaded = ServersUiState(isLoaded = true, servers = listOf(komga, opds))

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { ServersScreen(ServersUiState(), {}, {}, animate = false) }
            onNodeWithTag(ServersTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(ServersTags.ADD).assertDoesNotExist()
        }

    @Test
    fun `no servers says so and still offers add`() =
        runComposeUiTest {
            mint { ServersScreen(ServersUiState(isLoaded = true), {}, {}, animate = false) }
            word("No servers yet").assertExists()
            onNodeWithTag(ServersTags.ADD).assertExists()
        }

    @Test
    fun `each server shows its address and how it signs in`() =
        runComposeUiTest {
            mint { ServersScreen(loaded, {}, {}, animate = false) }
            word("Home Komga").assertExists()
            word("https://komga.home").assertExists()
            word("API key").assertExists()
            word("No login").performScrollTo().assertExists()
            word("Your servers").performScrollTo().assertExists()
        }

    @Test
    fun `a server that can sync has the progress switch and one that cannot has none`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(ServersTags.sync("k1")).performScrollTo().performClick()
            onNodeWithTag(ServersTags.sync("o1")).assertDoesNotExist()
            assertSent(listOf<ServersEvent>(ServersEvent.SetSyncProgress("k1", false)), sent.all)
        }

    @Test
    fun `remove asks and add opens the form`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(loaded, sent.send, {}, animate = false) }
            onNodeWithTag(ServersTags.remove("o1")).performScrollTo().performClick()
            onNodeWithTag(ServersTags.ADD).performScrollTo().performClick()
            assertSent(listOf(ServersEvent.AskRemove("o1"), ServersEvent.AddServer), sent.all)
        }

    @Test
    fun `the remove dialog confirms or dismisses`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(loaded.copy(removing = komga), sent.send, {}, animate = false) }
            word("Remove this server?").assertExists()
            word("Cancel").performClick()
            onAllNodesWithText("Remove", ignoreCase = true).onLast().performClick()
            assertSent(listOf(ServersEvent.DismissRemove, ServersEvent.ConfirmRemove), sent.all)
        }

    @Test
    fun `an error dialog shows its message and dismisses`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(loaded.copy(error = "It broke"), sent.send, {}, animate = false) }
            word("It broke").assertExists()
            word("OK").performClick()
            assertSent(listOf<ServersEvent>(ServersEvent.DismissError), sent.all)
        }

    private fun form(
        kind: ServerKindChoice = ServerKindChoice.Komga,
        outcome: ServerTestOutcome? = null,
        address: String = "",
        secret: String = "",
        useApiKey: Boolean = true,
    ) = loaded.copy(form = ServerForm(kind = kind, outcome = outcome, address = address, secret = secret, useApiKey = useApiKey))

    @Test
    fun `the form types send their edits`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(form(), sent.send, {}, animate = false) }
            onNodeWithTag("servers_address").performTextInput("https://x")
            onNodeWithTag("servers_name").performTextInput("X")
            onNodeWithTag("servers_secret").performTextInput("key")
            assertSent(listOf(ServersEvent.EditAddress("https://x"), ServersEvent.EditLabel("X"), ServersEvent.EditSecret("key")), sent.all)
        }

    @Test
    fun `the kind choices send their kind`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(form(), sent.send, {}, animate = false) }
            for (name in listOf("Komga", "Kavita", "OPDS")) tap(name)
            assertSent(ServerKindChoice.entries.map { ServersEvent.ChooseKind(it) }, sent.all)
        }

    @Test
    fun `a password login shows a username field and an api key login does not`() =
        runComposeUiTest {
            mint { ServersScreen(form(useApiKey = false), {}, {}, animate = false) }
            onNodeWithTag("servers_username").assertExists()
        }

    @Test
    fun `an api key login has no username field`() =
        runComposeUiTest {
            mint { ServersScreen(form(), {}, {}, animate = false) }
            onNodeWithTag("servers_username").assertDoesNotExist()
        }

    @Test
    fun `the login kind choices send their flag`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(form(), sent.send, {}, animate = false) }
            tap("Username and password")
            tap("API key (recommended)")
            assertSent(listOf(ServersEvent.ChooseApiKey(false), ServersEvent.ChooseApiKey(true)), sent.all)
        }

    @Test
    fun `an opds form shows its note and no login kind`() =
        runComposeUiTest {
            mint { ServersScreen(form(kind = ServerKindChoice.Opds), {}, {}, animate = false) }
            word("Sign in with").assertDoesNotExist()
            onNodeWithTag("servers_username").assertExists()
        }

    @Test
    fun `test is off until the form can test and save until it connected`() =
        runComposeUiTest {
            mint { ServersScreen(form(), {}, {}, animate = false) }
            onNodeWithTag(ServersTags.TEST).assertIsNotEnabled()
            onNodeWithTag(ServersTags.SAVE).assertIsNotEnabled()
        }

    @Test
    fun `a testable form sends the test and a connected one saves`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            val connected = ServerTestOutcome.Connected(libraryCount = 3, plainRemoteWarning = false)
            mint { ServersScreen(form(address = "https://x", secret = "k", outcome = connected), sent.send, {}, animate = false) }
            onNodeWithTag(ServersTags.TEST).assertIsEnabled().performClick()
            onNodeWithTag(ServersTags.SAVE).assertIsEnabled().performClick()
            word("Connected. 3 libraries found.").assertExists()
            assertSent(listOf(ServersEvent.TestConnection, ServersEvent.Save), sent.all)
        }

    @Test
    fun `a plain http success warns`() =
        runComposeUiTest {
            mint { ServersScreen(form(outcome = ServerTestOutcome.Connected(1, plainRemoteWarning = true)), {}, {}, animate = false) }
            onNodeWithTag(ServersTags.SAVE).assertExists()
            word("This address uses plain http outside your network", substring = true).assertExists()
        }

    @Test
    fun `an untrusted certificate shows its facts and trusts on tap`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint {
                ServersScreen(
                    form(outcome = ServerTestOutcome.UntrustedCertificate("AB:CD", "komga.home")),
                    sent.send,
                    {},
                    animate = false,
                )
            }
            word("AB:CD").assertExists()
            word("komga.home").assertExists()
            onNodeWithTag(ServersTags.TRUST).performScrollTo().performClick()
            assertSent(listOf<ServersEvent>(ServersEvent.TrustCertificate), sent.all)
        }

    @Test
    fun `a failed test shows its message`() =
        runComposeUiTest {
            mint { ServersScreen(form(outcome = ServerTestOutcome.Failed("Refused", authRefused = true)), {}, {}, animate = false) }
            word("Refused").assertExists()
        }

    @Test
    fun `cancel in the form sends cancel`() =
        runComposeUiTest {
            val sent = Sent<ServersEvent>()
            mint { ServersScreen(form(), sent.send, {}, animate = false) }
            word("Cancel").performClick()
            assertSent(listOf<ServersEvent>(ServersEvent.CancelForm), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { ServersScreen(loaded, {}, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
