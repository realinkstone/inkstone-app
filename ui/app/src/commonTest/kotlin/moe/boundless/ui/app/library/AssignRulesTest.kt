package moe.boundless.ui.app.library

import androidx.compose.ui.state.ToggleableState
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.assign_state_off
import moe.boundless.ui.app.resources.assign_state_on
import moe.boundless.ui.app.resources.assign_state_some
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssignRulesTest {
    private fun row(
        membership: CategoryMembership,
        target: Boolean? = null,
    ) = AssignRow("s1", "Isekai", membership, target)

    @Test
    fun `a row not tapped shows where the titles are now`() {
        assertEquals(ToggleableState.On, AssignRules.checkState(row(CategoryMembership.All)))
        assertEquals(ToggleableState.Indeterminate, AssignRules.checkState(row(CategoryMembership.Some)))
        assertEquals(ToggleableState.Off, AssignRules.checkState(row(CategoryMembership.None)))
    }

    @Test
    fun `a row tapped on shows ticked whatever it was`() {
        assertEquals(ToggleableState.On, AssignRules.checkState(row(CategoryMembership.None, target = true)))
        assertEquals(ToggleableState.On, AssignRules.checkState(row(CategoryMembership.Some, target = true)))
    }

    @Test
    fun `a row tapped off shows unticked whatever it was`() {
        assertEquals(ToggleableState.Off, AssignRules.checkState(row(CategoryMembership.All, target = false)))
        assertEquals(ToggleableState.Off, AssignRules.checkState(row(CategoryMembership.Some, target = false)))
    }

    @Test
    fun `each tick has words for a screen reader`() {
        assertEquals(Res.string.assign_state_on, AssignRules.description(row(CategoryMembership.All)))
        assertEquals(Res.string.assign_state_some, AssignRules.description(row(CategoryMembership.Some)))
        assertEquals(Res.string.assign_state_off, AssignRules.description(row(CategoryMembership.None)))
    }

    @Test
    fun `save waits for the categories to be read`() {
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = false)))
        assertTrue(AssignRules.canSave(CategoryAssignUiState(isLoaded = true)))
    }

    @Test
    fun `save does nothing twice`() {
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = true, isSaving = true)))
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = true, done = true)))
    }

    @Test
    fun `the new category field empties when a category was added`() {
        assertTrue(AssignRules.shouldClearField(previousRows = 2, rows = 3))
        assertFalse(AssignRules.shouldClearField(previousRows = 3, rows = 3))
    }
}
