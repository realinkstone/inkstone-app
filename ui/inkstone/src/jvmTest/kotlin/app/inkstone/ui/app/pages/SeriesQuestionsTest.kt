package app.inkstone.ui.app.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkTheme
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.SeriesRef
import moe.boundless.feature.series.DuplicateChoice
import moe.boundless.feature.series.DuplicatePrompt
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesUiState
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the title page asks and tells over itself. */
@OptIn(ExperimentalTestApi::class)
class SeriesQuestionsTest {
    private val duplicate =
        SeriesUiState(
            duplicate = DuplicatePrompt("Berserk", SeriesRef("mangadex", "berserk"), "MangaDex"),
        )

    private fun ComposeUiTest.page(
        sent: MutableList<SeriesEvent>,
        start: SeriesUiState,
        dark: Boolean = true,
    ): (SeriesUiState) -> Unit {
        var shown by mutableStateOf(start)
        setContent {
            InkTheme(dark = dark) {
                Box(Modifier.size(390.dp, 844.dp).background(Ink.colors.paper).testTag(PHONE)) {
                    SeriesQuestions(shown, { sent += it }, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        return { shown = it }
    }

    @Test
    fun `a title saved from another source asks what to do and each answer is sent`() {
        for ((label, choice) in listOf(
            "Link to the saved one" to DuplicateChoice.LinkInstead,
            "Add separately" to DuplicateChoice.AddSeparate,
            "Not now" to DuplicateChoice.Cancel,
        )) {
            runComposeUiTest {
                val sent = mutableListOf<SeriesEvent>()
                page(sent, duplicate)
                onNodeWithText("Already in your library").assertIsDisplayed()
                onNodeWithText("It is saved from MangaDex", substring = true).assertIsDisplayed()
                onNodeWithText(label).performClick()
                assertEquals(listOf<SeriesEvent>(SeriesEvent.ResolveDuplicate(choice)), sent)
            }
        }
    }

    @Test
    fun `a notice shows and is marked shown`() =
        runComposeUiTest {
            val sent = mutableListOf<SeriesEvent>()
            mainClock.autoAdvance = false
            page(sent, SeriesUiState(message = UserMessage(7, "Linked to MangaDex.")))
            mainClock.advanceTimeBy(500)
            onNodeWithText("Linked to MangaDex.").assertIsDisplayed()
            mainClock.advanceTimeBy(5_000)
            assertEquals(listOf<SeriesEvent>(SeriesEvent.MessageShown(7)), sent)
        }

    /** A picture for a person to look at: set INK_SERIES_SHOTS to a folder. */
    @Test
    fun shots() {
        val folder = System.getenv("INK_SERIES_SHOTS")?.let(::File) ?: return
        folder.mkdirs()
        for (dark in listOf(true, false)) {
            runComposeUiTest {
                page(mutableListOf(), duplicate, dark)
                waitForIdle()
                val name = "duplicate-${if (dark) "dark" else "light"}.png"
                ImageIO.write(onNodeWithTag(PHONE).captureToImage().toAwtImage(), "png", File(folder, name))
            }
        }
    }

    private companion object {
        const val PHONE = "phone"
    }
}
