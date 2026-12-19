package moe.boundless.kmp.library.assign

import androidx.compose.ui.state.ToggleableState
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CategoryMembership
import moe.boundless.feature.library.AssignRow
import moe.boundless.feature.library.CategoryAssignUiState
import moe.boundless.kmp.R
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
        assertEquals(R.string.library_assign_state_on, AssignRules.descriptionRes(row(CategoryMembership.All)))
        assertEquals(R.string.library_assign_state_some, AssignRules.descriptionRes(row(CategoryMembership.Some)))
        assertEquals(R.string.library_assign_state_off, AssignRules.descriptionRes(row(CategoryMembership.None)))
    }

    @Test
    fun `save waits for the shelves to be read`() {
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = false)))
        assertTrue(AssignRules.canSave(CategoryAssignUiState(isLoaded = true)))
    }

    @Test
    fun `save does nothing twice`() {
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = true, isSaving = true)))
        assertFalse(AssignRules.canSave(CategoryAssignUiState(isLoaded = true, done = true)))
    }

    @Test
    fun `the new shelf field empties when a shelf was added`() {
        assertTrue(AssignRules.shouldClearField(previousRows = 2, rows = 3))
        assertFalse(AssignRules.shouldClearField(previousRows = 3, rows = 3))
    }

    @Test
    fun `the holder key says which titles the sheet is for`() {
        val key = AssignRules.viewModelKey(listOf(SeriesRef("a", "1"), SeriesRef("b", "2")))
        assertEquals("assign:a:1,b:2", key)
    }

    @Test
    fun `different titles get different holder keys`() {
        val one = AssignRules.viewModelKey(listOf(SeriesRef("a", "1")))
        val other = AssignRules.viewModelKey(listOf(SeriesRef("a", "2")))
        assertTrue(one != other)
    }
}
