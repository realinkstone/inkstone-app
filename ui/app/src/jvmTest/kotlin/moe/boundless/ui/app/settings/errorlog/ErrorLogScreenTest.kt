package moe.boundless.ui.app.settings.errorlog

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.diagnostics.ErrorEntry
import moe.boundless.feature.settings.errorlog.ErrorLogEvent
import moe.boundless.feature.settings.errorlog.ErrorLogUiState
import moe.boundless.feature.settings.errorlog.ReportPurpose
import moe.boundless.feature.settings.errorlog.ReportRequest
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ErrorLogScreenTest {
    private val entries =
        listOf(
            ErrorEntry(2, LogLevel.Error, "Boom happened", 10, 20, count = 3),
            ErrorEntry(1, LogLevel.Warning, "Slow source", 5, 6, source = "MangaDex"),
        )
    private val loaded = ErrorLogUiState(isLoaded = true, entries = entries, keptDays = 7)

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        state: ErrorLogUiState = loaded,
        sent: Sent<ErrorLogEvent> = Sent(),
        delivered: MutableList<Pair<ReportPurpose, String>> = mutableListOf(),
        onBack: (() -> Unit)? = {},
    ) = mint { ErrorLogScreen(state, sent.send, onBack, { p, t -> delivered += p to t }, { "t$it" }, animate = false) }

    @Test
    fun `a page still loading shows no rows`() =
        runComposeUiTest {
            show(ErrorLogUiState())
            onNodeWithTag(ErrorLogTags.SCREEN).assertIsDisplayed()
            onNodeWithTag(ErrorLogTags.SHARE).assertDoesNotExist()
            word("No errors logged.").assertDoesNotExist()
        }

    @Test
    fun `an empty log says so and has no actions`() =
        runComposeUiTest {
            show(ErrorLogUiState(isLoaded = true))
            word("No errors logged.").assertExists()
            onNodeWithTag(ErrorLogTags.SHARE).assertDoesNotExist()
            onNodeWithTag(ErrorLogTags.CLEAR).assertDoesNotExist()
        }

    @Test
    fun `entries show their count level time and header`() =
        runComposeUiTest {
            show()
            word("2 entries · kept 7 days").assertExists()
            word("Error  ×3").assertExists()
            word("Warning").assertExists()
            word("t20").assertExists()
            word("Boom happened").assertExists()
            onNodeWithTag(ErrorLogTags.entry(1)).assertExists()
        }

    @Test
    fun `a single entry is counted in the singular`() =
        runComposeUiTest {
            show(loaded.copy(entries = entries.take(1)))
            word("1 entry · kept 7 days").assertExists()
        }

    @Test
    fun `a source entry says the fault is the sources`() =
        runComposeUiTest {
            show()
            word("Source MangaDex").assertExists()
            word("This came from the source, not from Reader.", substring = true).assertExists()
        }

    @Test
    fun `tapping an entry sends its toggle`() =
        runComposeUiTest {
            val sent = Sent<ErrorLogEvent>()
            show(sent = sent)
            onNodeWithTag(ErrorLogTags.entry(2)).performClick()
            assertSent(listOf<ErrorLogEvent>(ErrorLogEvent.ToggleExpanded(2)), sent.all)
        }

    @Test
    fun `share copy and clear send their events`() =
        runComposeUiTest {
            val sent = Sent<ErrorLogEvent>()
            show(sent = sent)
            onNodeWithTag(ErrorLogTags.SHARE).performClick()
            onNodeWithTag(ErrorLogTags.COPY).performClick()
            onNodeWithTag(ErrorLogTags.CLEAR).performClick()
            assertSent(
                listOf(
                    ErrorLogEvent.BuildReport(ReportPurpose.Share),
                    ErrorLogEvent.BuildReport(ReportPurpose.Clipboard),
                    ErrorLogEvent.AskClear,
                ),
                sent.all,
            )
        }

    @Test
    fun `a built report is delivered once and acknowledged`() =
        runComposeUiTest {
            val sent = Sent<ErrorLogEvent>()
            val delivered = mutableListOf<Pair<ReportPurpose, String>>()
            show(loaded.copy(report = ReportRequest(5, ReportPurpose.Clipboard, "the report")), sent, delivered)
            waitForIdle()
            assertSent(listOf(ReportPurpose.Clipboard to "the report"), delivered)
            assertSent(listOf<ErrorLogEvent>(ErrorLogEvent.ReportHandled(5, true)), sent.all)
        }

    @Test
    fun `the clear dialog confirms or dismisses`() =
        runComposeUiTest {
            val sent = Sent<ErrorLogEvent>()
            show(loaded.copy(confirmingClear = true), sent)
            word("Clear error log?").assertExists()
            word("Cancel").performClick()
            onAllNodesWithText("Clear", ignoreCase = true).onLast().performClick()
            assertSent(listOf(ErrorLogEvent.DismissClear, ErrorLogEvent.ConfirmClear), sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            show(onBack = { backs++ })
            tapBack()
            assertEquals(1, backs)
        }
}
