package moe.boundless.feature.sources

import moe.boundless.feature.sources.catalog.CatalogPhase
import moe.boundless.feature.sources.catalog.RepoCatalogUiState
import moe.boundless.feature.sources.home.SourcesHomeUiState
import moe.boundless.feature.sources.home.UpdateCheckStatus
import moe.boundless.feature.sources.settings.SettingsPhase
import moe.boundless.feature.sources.settings.SourceSettingsUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourcesStateDefaultsTest {
    @Test
    fun `the sources screen starts empty under the all filter and not loaded`() {
        val state = SourcesHomeUiState()

        assertTrue(state.installed.isEmpty())
        assertTrue(state.repos.isEmpty())
        assertEquals(MediumFilter.All, state.mediumFilter)
        assertEquals(UpdateCheckStatus.Idle, state.updateCheck)
        assertFalse(state.isLoaded)
        assertNull(state.navRequest)
        assertNull(state.launchReport)
    }

    @Test
    fun `a catalog starts loading for the repository it was opened with`() {
        val state = RepoCatalogUiState(repoUrl = "https://example.com/repo", repoName = "example.com")

        assertEquals(CatalogPhase.Loading, state.phase)
        assertEquals(MediumFilter.All, state.mediumFilter)
        assertEquals("", state.query)
        assertNull(state.error)
    }

    @Test
    fun `a source settings screen starts loading with the common switches in their defaults`() {
        val state = SourceSettingsUiState()

        assertEquals(SettingsPhase.Loading, state.phase)
        assertTrue(state.enabled)
        assertFalse(state.alwaysIncognito)
        assertFalse(state.allowAllHosts)
        assertNull(state.ratingOverride)
        assertNull(state.account)
    }
}
