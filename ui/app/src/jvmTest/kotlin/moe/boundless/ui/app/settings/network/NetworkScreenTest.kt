package moe.boundless.ui.app.settings.network

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.feature.settings.network.ConnectionTestState
import moe.boundless.feature.settings.network.NetworkEvent
import moe.boundless.feature.settings.network.NetworkUiState
import moe.boundless.feature.settings.network.security.SecurityCheckState
import moe.boundless.feature.settings.network.security.SecurityChecksEvent
import moe.boundless.feature.settings.network.security.SecurityChecksUiState
import moe.boundless.feature.settings.network.security.SecurityOutcome
import moe.boundless.feature.settings.network.security.SecurityRow
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.flip
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NetworkScreenTest {
    private val loaded = NetworkUiState(isLoaded = true)

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            mint { NetworkScreen(NetworkUiState(), {}, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(NetworkTags.TEST).assertDoesNotExist()
            word("Sync").assertDoesNotExist()
        }

    @Test
    fun `the test button sends the test`() =
        runComposeUiTest {
            val sent = Sent<NetworkEvent>()
            mint { NetworkScreen(loaded, sent.send, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.TEST).performClick()
            assertSent(listOf<NetworkEvent>(NetworkEvent.RunTest), sent.all)
        }

    @Test
    fun `a test under way swaps the button for a spinner`() =
        runComposeUiTest {
            mint { NetworkScreen(loaded.copy(test = ConnectionTestState.Testing), {}, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.TEST).assertDoesNotExist()
        }

    @Test
    fun `a connected test reports the time and a failed one its message`() =
        runComposeUiTest {
            mint { NetworkScreen(loaded.copy(test = ConnectionTestState.Connected(42)), {}, {}, {}, animate = false) }
            word("Connected in 42 ms.").assertExists()
        }

    @Test
    fun `a failed test shows its message`() =
        runComposeUiTest {
            mint { NetworkScreen(loaded.copy(test = ConnectionTestState.Failed("No route")), {}, {}, {}, animate = false) }
            word("No route").assertExists()
        }

    @Test
    fun `the switches send their flips`() =
        runComposeUiTest {
            val sent = Sent<NetworkEvent>()
            mint { NetworkScreen(loaded, sent.send, {}, {}, animate = false) }
            flip("Sync only on Wi-Fi")
            flip("Treat this device as online")
            flip("Open the browser for me")
            flip("Keep sites verified")
            assertSent(
                listOf(
                    NetworkEvent.SetSyncWifiOnly(true),
                    NetworkEvent.SetAssumeOnline(true),
                    NetworkEvent.SetAutoOpenSecurityChecks(true),
                    NetworkEvent.SetKeepSitesVerified(false),
                ),
                sent.all,
            )
        }

    @Test
    fun `the security row sums up the counts`() =
        runComposeUiTest {
            val state = loaded.copy(securityVerified = 3, securityNeedsYou = 2, securityFailed = 1)
            mint { NetworkScreen(state, {}, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.REVIEW).performScrollTo()
            word("3 verified, 2 need you, 1 couldn", substring = true).assertExists()
        }

    @Test
    fun `a single check that needs you is said in the singular`() =
        runComposeUiTest {
            mint { NetworkScreen(loaded.copy(securityNeedsYou = 1), {}, {}, {}, animate = false) }
            word("1 needs you").performScrollTo().assertExists()
        }

    @Test
    fun `nothing pending says nothing needs you`() =
        runComposeUiTest {
            mint { NetworkScreen(loaded, {}, {}, {}, animate = false) }
            word("Nothing needs you right now.").performScrollTo().assertExists()
        }

    @Test
    fun `review security checks calls its callback`() =
        runComposeUiTest {
            var reviews = 0
            mint { NetworkScreen(loaded, {}, {}, { reviews++ }, animate = false) }
            onNodeWithTag(NetworkTags.REVIEW).performScrollTo().performClick()
            assertEquals(1, reviews)
        }

    @Test
    fun `reset asks first and then sends the reset`() =
        runComposeUiTest {
            val sent = Sent<NetworkEvent>()
            mint { NetworkScreen(loaded, sent.send, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.RESET).performScrollTo().performClick()
            word("Reset security check memory?").assertExists()
            assertTrue(sent.all.isEmpty())
            word("Reset").performClick()
            assertSent(listOf<NetworkEvent>(NetworkEvent.ResetSecurityMemory), sent.all)
            word("Reset security check memory?").assertDoesNotExist()
        }

    @Test
    fun `cancelling the reset sends nothing`() =
        runComposeUiTest {
            val sent = Sent<NetworkEvent>()
            mint { NetworkScreen(loaded, sent.send, {}, {}, animate = false) }
            onNodeWithTag(NetworkTags.RESET).performScrollTo().performClick()
            word("Cancel").performClick()
            assertTrue(sent.all.isEmpty())
            word("Reset security check memory?").assertDoesNotExist()
        }

    @Test
    fun `a finished reset shows its notice and acknowledges it`() =
        runComposeUiTest {
            val sent = Sent<NetworkEvent>()
            mint { NetworkScreen(loaded.copy(securityMemoryReset = true), sent.send, {}, {}, animate = false) }
            word("Security check memory reset.").assertExists()
            word("OK").performClick()
            assertSent(listOf<NetworkEvent>(NetworkEvent.SecurityMemoryResetShown), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { NetworkScreen(loaded, {}, { backs++ }, {}, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }

    private fun row(
        host: String,
        state: SecurityCheckState,
        until: Long? = null,
    ) = SecurityRow("https://$host", host, state, until)

    @Test
    fun `the checks sheet groups the sites by their state`() =
        runComposeUiTest {
            val state =
                SecurityChecksUiState(
                    isLoaded = true,
                    rows =
                        listOf(
                            row("a.example", SecurityCheckState.NeedsYou),
                            row("b.example", SecurityCheckState.Verified, 5),
                            row("c.example", SecurityCheckState.Failed, 9),
                            row("d.example", SecurityCheckState.Checking),
                        ),
                )
            mint { SecurityChecksSheet(state, {}, {}, { "t$it" }, animate = false) }
            for (group in listOf("Needs you", "Checking", "Verified")) word(group).assertExists()
            word("Good until t5").assertExists()
            word("try again after t9", substring = true).assertExists()
            onNodeWithTag("network_checks_row_a.example").assertExists()
        }

    @Test
    fun `the checks sheet sends verify forget and try now`() =
        runComposeUiTest {
            val sent = Sent<SecurityChecksEvent>()
            val state =
                SecurityChecksUiState(
                    isLoaded = true,
                    rows =
                        listOf(
                            row("a.example", SecurityCheckState.NeedsYou),
                            row("b.example", SecurityCheckState.Verified, 5),
                            row("c.example", SecurityCheckState.Failed, 9),
                        ),
                )
            mint { SecurityChecksSheet(state, sent.send, {}, { "t$it" }, animate = false) }
            word("Verify in browser").performClick()
            word("Forget").performClick()
            word("Try now").performClick()
            assertSent(
                listOf(
                    SecurityChecksEvent.Verify("https://a.example"),
                    SecurityChecksEvent.Forget("https://b.example"),
                    SecurityChecksEvent.Verify("https://c.example"),
                ),
                sent.all,
            )
        }

    @Test
    fun `an empty checks sheet says nothing needs you and shows the outcome`() =
        runComposeUiTest {
            val state = SecurityChecksUiState(isLoaded = true, outcome = SecurityOutcome.Verified)
            mint { SecurityChecksSheet(state, {}, {}, { "" }, animate = false) }
            onAllNodesWithText("Nothing needs you right now.", ignoreCase = true).assertCountEquals(1)
            onNodeWithTag("network_checks_outcome").assertExists()
        }

    @Test
    fun `a checks sheet still loading shows no groups`() =
        runComposeUiTest {
            mint { SecurityChecksSheet(SecurityChecksUiState(), {}, {}, { "" }, animate = false) }
            word("Nothing needs you right now.").assertDoesNotExist()
        }

    @Test
    fun `done dismisses the checks sheet`() =
        runComposeUiTest {
            var done = 0
            mint { SecurityChecksSheet(SecurityChecksUiState(isLoaded = true), {}, { done++ }, { "" }, animate = false) }
            word("Done").performClick()
            assertEquals(1, done)
        }
}
