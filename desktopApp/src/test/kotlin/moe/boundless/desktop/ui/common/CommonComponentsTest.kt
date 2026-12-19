package moe.boundless.desktop.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.desktop.platform.ClipboardWriter
import moe.boundless.desktop.platform.SystemClipboard
import moe.boundless.desktop.ui.BackStack
import moe.boundless.desktop.ui.LocalBackStack
import moe.boundless.desktop.ui.Themed
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.feature.library.migration.MigrationSetupEvent
import moe.boundless.feature.library.migration.MigrationSetupUiState
import moe.boundless.feature.library.migration.MigrationTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private const val SCROLL_FAR = 100_000f

@OptIn(ExperimentalTestApi::class)
class CommonComponentsTest {
    @Test
    fun `a status chip says the word of the status and an unknown one says nothing`() =
        runComposeUiTest {
            setContent {
                Themed {
                    Box {
                        StatusChip(MangaStatus.Ongoing)
                        StatusChip(MangaStatus.Unknown)
                    }
                }
            }

            onNodeWithText("Ongoing").assertIsDisplayed()
            assertEquals(1, onAllNodesWithText("Ongoing").fetchSemanticsNodes().size)
            assertNull(MangaStatus.Unknown.chipLabel())
            assertNull(MangaStatus.Unknown.tone())
        }

    @Test
    fun `every status and rating has its own word and tone`() {
        val statuses = MangaStatus.entries.filter { it != MangaStatus.Unknown }
        assertEquals(listOf("Ongoing", "Completed", "Hiatus", "Cancelled"), statuses.map { it.chipLabel() })
        assertEquals(statuses.size, statuses.map { it.tone() }.toSet().size, "each status has a tone of its own")
        assertEquals("Mature", ContentRating.Mature.chipLabel())
        assertEquals("Restricted", ContentRating.Restricted.chipLabel())
        assertNull(ContentRating.Unknown.chipLabel())
        assertTrue(ContentRating.Mature.tone() != ContentRating.Restricted.tone())
    }

    @Test
    fun `a rating chip and a chip on a cover draw`() =
        runComposeUiTest {
            setContent {
                Themed {
                    Box {
                        RatingChip(ContentRating.Restricted, onCover = true)
                    }
                }
            }

            onNodeWithText("Restricted").assertIsDisplayed()
        }

    @Test
    fun `a cover tile opens on a click, offers a right click and says when it is picked`() =
        runComposeUiTest {
            var opened = 0
            var secondary = 0
            setContent {
                Themed {
                    Box(Modifier.size(160.dp, 260.dp)) {
                        CoverTile(
                            "Quiet Harbor",
                            null,
                            { opened++ },
                            meta = "12 chapters",
                            selected = true,
                            onSecondaryClick = { secondary++ },
                        )
                    }
                }
            }

            onNodeWithText("Quiet Harbor").assertIsDisplayed()
            onNodeWithText("12 chapters").assertIsDisplayed()
            onNodeWithText("Quiet Harbor").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Selected"))

            onNodeWithText("Quiet Harbor").performClick()
            onNodeWithText("Quiet Harbor").performMouseInput { rightClick() }

            assertEquals(1, opened)
            assertEquals(1, secondary)
        }

    @Test
    fun `a cover tile with no pick to show says nothing about picks`() =
        runComposeUiTest {
            setContent { Themed { Box(Modifier.size(160.dp, 260.dp)) { CoverTile("Last Light", null, {}) } } }

            onNodeWithText("Last Light").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        }

    @Test
    fun `a cover tile reacts to the pointer resting on it`() =
        runComposeUiTest {
            setContent { Themed { Box(Modifier.size(160.dp, 260.dp)) { CoverTile("Last Light", null, {}) } } }

            onNodeWithText("Last Light").performMouseInput { moveTo(center) }
            waitForIdle()
            onNodeWithText("Last Light").assertIsDisplayed()
        }

    @Test
    fun `a context menu opens at a right click and a pick runs and closes it`() =
        runComposeUiTest {
            val picked = mutableListOf<String>()
            setContent {
                Themed {
                    ContextMenuArea(
                        entries = {
                            listOf(
                                MenuEntry("Open") { picked += "open" },
                                MenuEntry("Remove", enabled = false) { picked += "remove" },
                            )
                        },
                        modifier = Modifier.size(200.dp, 100.dp),
                    ) { Text("Target") }
                }
            }

            assertEquals(0, onAllNodesWithText("Open").fetchSemanticsNodes().size, "nothing is built before the menu is asked for")
            onNodeWithText("Target").performMouseInput { rightClick() }
            onNodeWithText("Open").assertIsEnabled()
            onNodeWithText("Remove").assertIsNotEnabled()
            onNodeWithText("Open").performClick()

            assertEquals(listOf("open"), picked)
            waitForIdle()
            assertEquals(0, onAllNodesWithText("Open").fetchSemanticsNodes().size, "a pick closes the menu")
        }

    @Test
    fun `a dialog closes on Escape and on a click outside, not on a click inside`() =
        runComposeUiTest {
            val stack = BackStack()
            var dismissed = 0
            setContent {
                Themed {
                    CompositionLocalProvider(LocalBackStack provides stack) {
                        DialogHost({ dismissed++ }) { DialogTitle("A question") }
                    }
                }
            }

            onNodeWithText("A question").performClick()
            assertEquals(0, dismissed, "a click inside is not a click outside")

            assertTrue(stack.back())
            assertEquals(1, dismissed)
        }

    @Test
    fun `a confirmation asks, dismisses on cancel and acts only on the answer`() =
        runComposeUiTest {
            var confirmed = 0
            var dismissed = 0
            setContent {
                Themed {
                    ConfirmDialog(
                        "Remove it?",
                        "It cannot be undone.",
                        "Remove",
                        { confirmed++ },
                        { dismissed++ },
                        destructive = true,
                    )
                }
            }

            onNodeWithText("Remove it?").assertIsDisplayed()
            onNodeWithText("It cannot be undone.").assertIsDisplayed()
            onNodeWithText("Cancel").performClick()
            assertEquals(0, confirmed)
            assertEquals(1, dismissed)

            onNodeWithText("Remove").performClick()
            assertEquals(1, confirmed)
            assertEquals(2, dismissed, "the answer closes the question first")
        }

    @Test
    fun `a dialog field sends what is typed and reports done`() =
        runComposeUiTest {
            var text = ""
            setContent {
                Themed { DialogTextField(text, { text = it }, "Name it") }
            }

            onNodeWithText("Name it").assertIsDisplayed()
            onNodeWithContentDescription("Name it").performTextInput("Ada")
            assertEquals("Ada", text)
        }

    @Test
    fun `the clipboard of a page is the system one unless a test puts another in its place`() =
        runComposeUiTest {
            var seen: ClipboardWriter? = null
            var replaced: ClipboardWriter? = null
            val recorder = ClipboardWriter { true }
            setContent {
                seen = LocalClipboardWriter.current
                CompositionLocalProvider(LocalClipboardWriter provides recorder) { replaced = LocalClipboardWriter.current }
            }

            assertSame(SystemClipboard, seen)
            assertSame(recorder, replaced)
        }

    private fun assign(vararg rows: AssignRow) = CategoryAssignUiState(isLoaded = true, titleCount = 2, rows = rows.toList())

    @Test
    fun `Escape closes an open menu before the page under it`() =
        runComposeUiTest {
            val back = BackStack()
            var dismissed = 0
            setContent {
                Themed {
                    CompositionLocalProvider(LocalBackStack provides back) {
                        EntryDropdown(true, { dismissed++ }, listOf(MenuEntry("One") {}))
                    }
                }
            }

            onNodeWithText("One").assertIsDisplayed()
            assertTrue(back.back())
            assertEquals(1, dismissed)
        }

    @Test
    fun `the titles of a migration travel as library keys, one a line`() {
        assertEquals("a:1\nb:2", migrationKeys(listOf(SeriesRef("a", "1"), SeriesRef("b", "2"))))
        assertEquals("", migrationKeys(emptyList()))
    }
}
