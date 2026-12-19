package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignEvent
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.ui.app.library.AssignTags
import moe.boundless.ui.app.library.CategoryAssignSheet
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The shared Mint category sheet: what it draws for each state, and the one event each touch sends. */
@OptIn(ExperimentalTestApi::class)
class MintAssignSheetTest {
    private val phone = Size(402f, 760f)
    private val events = mutableListOf<CategoryAssignEvent>()
    private var dismissed = 0

    private val loaded =
        CategoryAssignUiState(
            isLoaded = true,
            titleCount = 3,
            rows =
                listOf(
                    AssignRow("a", "Reading", CategoryMembership.All, null),
                    AssignRow("b", "Plan to read", CategoryMembership.Some, null),
                    AssignRow("c", "Finished", CategoryMembership.None, null),
                    AssignRow("d", "Favourites", CategoryMembership.None, true),
                ),
        )

    private fun ComposeUiTest.show(state: CategoryAssignUiState) {
        setContent {
            MintTheme {
                CategoryAssignSheet(state = state, onEvent = { events += it }, onDismiss = { dismissed++ }, animate = false)
            }
        }
        waitForIdle()
    }

    @Test
    fun `the sheet with categories`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            shot("mint-assign")
        }

    @Test
    fun `the sheet while it saves with a refusal under the field`() =
        runSkikoComposeUiTest(phone) {
            show(
                loaded.copy(
                    isSaving = true,
                    inputError = "That category already exists",
                    error = ScreenError("Offline", ErrorKind.Network),
                ),
            )
            shot("mint-assign-saving")
        }

    @Test
    fun `the sheet with no categories and the one still loading`() =
        runSkikoComposeUiTest(phone) {
            show(CategoryAssignUiState(isLoaded = true, titleCount = 1))
            onNodeWithTag(AssignTags.EMPTY).assertExists()
            shot("mint-assign-empty")
        }

    @Test
    fun `the sheet while it loads has nothing to save`() =
        runSkikoComposeUiTest(phone) {
            show(CategoryAssignUiState(titleCount = 2))
            onNodeWithTag(AssignTags.LOADING).assertExists()
            onNodeWithTag(AssignTags.SAVE).assertIsNotEnabled()
            shot("mint-assign-loading")
        }

    @Test
    fun `a tap on a category toggles it`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            onNodeWithTag(AssignTags.row("b")).performClick()
            assertEquals(CategoryAssignEvent.Toggle("b"), events.last())
        }

    @Test
    fun `save sends save and cancel closes`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            onNodeWithTag(AssignTags.SAVE).assertIsEnabled().performClick()
            assertEquals(CategoryAssignEvent.Save, events.last())
            onNodeWithTag(AssignTags.CANCEL).performClick()
            assertEquals(1, dismissed)
        }

    @Test
    fun `save is off while it saves`() =
        runSkikoComposeUiTest(phone) {
            show(loaded.copy(isSaving = true))
            onNodeWithTag(AssignTags.SAVE).assertIsNotEnabled()
        }

    @Test
    fun `a new category is made from the field`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            onNodeWithTag(AssignTags.CREATE).assertIsNotEnabled()
            onNodeWithTag(AssignTags.FIELD).performTextInput("Seasonal")
            onNodeWithTag(AssignTags.CREATE).assertIsEnabled().performClick()
            assertTrue(CategoryAssignEvent.CreateAndTick("Seasonal") in events)
        }

    @Test
    fun `typing after a refusal asks to clear it`() =
        runSkikoComposeUiTest(phone) {
            show(loaded.copy(inputError = "That category already exists"))
            onNodeWithTag(AssignTags.FIELD).performTextInput("x")
            assertTrue(CategoryAssignEvent.ClearInputError in events)
        }
}
