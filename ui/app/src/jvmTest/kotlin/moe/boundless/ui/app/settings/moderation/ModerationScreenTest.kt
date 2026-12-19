package moe.boundless.ui.app.settings.moderation

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.common.UserMessage
import moe.boundless.data.moderation.HeldComment
import moe.boundless.data.moderation.ModeratedComment
import moe.boundless.data.moderation.PanelOverview
import moe.boundless.feature.settings.moderation.HeldState
import moe.boundless.feature.settings.moderation.ModerationAccess
import moe.boundless.feature.settings.moderation.ModerationEvent
import moe.boundless.feature.settings.moderation.ModerationSection
import moe.boundless.feature.settings.moderation.ModerationUiState
import moe.boundless.feature.settings.moderation.OverviewState
import moe.boundless.feature.settings.moderation.SectionPhase
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tapBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModerationScreenTest {
    private val creator = ModerationUiState(access = ModerationAccess.Creator)

    private fun comment(
        id: String,
        body: String,
    ) = ModeratedComment(
        id = id,
        body = body,
        status = "held",
        createdAtMillis = 1,
        threadId = null,
        thread = null,
        score = 0,
        rating = null,
        gifUrl = null,
        isSpoiler = false,
        chapterLabel = null,
        openReportCount = 0,
        author = null,
    )

    private fun held(
        rows: List<HeldComment>,
        page: Int = 1,
        pages: Int = 1,
        phase: SectionPhase = SectionPhase.Ready,
        error: String? = null,
    ) = creator.copy(
        section = ModerationSection.Held,
        held = HeldState(rows = rows, total = rows.size, page = page, pageCount = pages, phase = phase, error = error),
    )

    private fun ComposeUiTest.show(
        state: ModerationUiState,
        sent: Sent<ModerationEvent>,
    ) = mint { ModerationScreen(state, sent.send, { "rel$it" }, { "dt$it" }, { "d$it" }, {}, animate = false) }

    @Test
    fun `checking shows no panel`() =
        runComposeUiTest {
            show(ModerationUiState(), Sent())
            onNodeWithTag("moderation_refresh").assertDoesNotExist()
            onNodeWithText("Creator only", ignoreCase = true).assertDoesNotExist()
        }

    @Test
    fun `signed out asks to sign in`() =
        runComposeUiTest {
            show(ModerationUiState(access = ModerationAccess.SignedOut), Sent())
            onNodeWithText("Sign in to moderate", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("moderation_refresh").assertDoesNotExist()
        }

    @Test
    fun `another account is told creator only`() =
        runComposeUiTest {
            show(ModerationUiState(access = ModerationAccess.NotCreator), Sent())
            onNodeWithText("Creator only", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("moderation_section_Reports").assertDoesNotExist()
        }

    @Test
    fun `the creator picks a section`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(creator, sent)
            for (section in listOf(ModerationSection.Reports, ModerationSection.Held, ModerationSection.Accounts)) {
                onNodeWithTag("moderation_section_${section.name}").performScrollTo().performClick()
            }
            assertEquals(
                listOf<ModerationEvent>(
                    ModerationEvent.Select(ModerationSection.Reports),
                    ModerationEvent.Select(ModerationSection.Held),
                    ModerationEvent.Select(ModerationSection.Accounts),
                ),
                sent.all,
            )
        }

    @Test
    fun `refresh sends its event`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(creator, sent)
            onNodeWithTag("moderation_refresh").performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.Refresh), sent.all)
        }

    @Test
    fun `the overview opens reports from the waiting row`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            val overview = PanelOverview(2, 3, 1, 0, 0, 0, 0, 0, 0, 0, 0)
            show(creator.copy(overview = OverviewState(overview, SectionPhase.Ready)), sent)
            onNodeWithTag("moderation_waiting_reports").performScrollTo().performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.Select(ModerationSection.Reports)), sent.all)
        }

    @Test
    fun `a failed overview offers try again`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(creator.copy(overview = OverviewState(null, SectionPhase.Failed, "Offline")), sent)
            onNodeWithText("Offline", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Try again", ignoreCase = true).performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.Refresh), sent.all)
        }

    @Test
    fun `an empty held list says nothing is held and has no load more`() =
        runComposeUiTest {
            show(held(emptyList()), Sent())
            onNodeWithText("Nothing held", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("moderation_load_more").assertDoesNotExist()
        }

    @Test
    fun `a held list shows its comments`() =
        runComposeUiTest {
            show(held(listOf(HeldComment(comment("c1", "first words"), 2), HeldComment(comment("c2", "second words"), 1))), Sent())
            onNodeWithText("first words", substring = true, ignoreCase = true).assertIsDisplayed()
            onNodeWithText("second words", substring = true, ignoreCase = true).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `load more shows while there are more pages and sends its event`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(held(listOf(HeldComment(comment("c1", "words"), 2)), page = 1, pages = 3), sent)
            onNodeWithTag("moderation_load_more").performScrollTo().performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.LoadMore), sent.all)
        }

    @Test
    fun `the last page has no load more`() =
        runComposeUiTest {
            show(held(listOf(HeldComment(comment("c1", "words"), 2)), page = 3, pages = 3), Sent())
            onNodeWithTag("moderation_load_more").assertDoesNotExist()
        }

    @Test
    fun `a failed list with no rows offers try again`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(held(emptyList(), phase = SectionPhase.Failed, error = "Server said no"), sent)
            onNodeWithText("Server said no", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Try again", ignoreCase = true).performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.Refresh), sent.all)
        }

    @Test
    fun `release asks first and then sends with the reason`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(held(listOf(HeldComment(comment("c1", "words"), 2))), sent)
            onNodeWithText("Release", ignoreCase = true).performScrollTo().performClick()
            assertEquals(emptyList(), sent.all)
            onNodeWithText("Release this comment?", ignoreCase = true).assertIsDisplayed()
            onNodeWithTag("moderation_confirm").performClick()
            assertEquals(listOf<ModerationEvent>(ModerationEvent.ReleaseComment("c1", "")), sent.all)
        }

    @Test
    fun `remove asks first and a cancel sends nothing`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(held(listOf(HeldComment(comment("c1", "words"), 2))), sent)
            onNodeWithText("Remove comment", ignoreCase = true).performScrollTo().performClick()
            onNodeWithText("Cancel", ignoreCase = true).performClick()
            assertEquals(emptyList(), sent.all)
        }

    @Test
    fun `a notice shows and a tap reports it shown`() =
        runComposeUiTest {
            val sent = Sent<ModerationEvent>()
            show(creator.copy(message = UserMessage(2, "Comment released")), sent)
            onNodeWithText("Comment released", ignoreCase = true).assertIsDisplayed()
            onNodeWithText("Comment released", ignoreCase = true).performClick()
            assertTrue(ModerationEvent.MessageShown(2) in sent.all)
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            mint { ModerationScreen(creator, {}, { it }, { it }, { it }, { backs++ }, animate = false) }
            tapBack()
            assertEquals(1, backs)
        }
}
