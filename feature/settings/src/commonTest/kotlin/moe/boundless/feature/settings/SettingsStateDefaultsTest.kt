package moe.boundless.feature.settings

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsStateDefaultsTest {
    @Test
    fun `the content section starts with the actions of a fresh install`() {
        val section = ContentSection()
        val settings = ContentSettings()

        assertEquals(settings.configuredAction(ContentRating.Unknown), section.unknownAction)
        assertEquals(settings.configuredAction(ContentRating.Mature), section.matureAction)
        assertEquals(settings.configuredAction(ContentRating.Restricted), section.restrictedAction)
    }

    @Test
    fun `a fresh install shows both floors in force and adult sources unavailable`() {
        val section = ContentSection()

        assertTrue(section.matureLocked)
        assertTrue(section.restrictedLocked)
        assertFalse(section.showAdultSources)
        assertFalse(section.canShowAdultSources)
    }

    @Test
    fun `sources update on launch by default and nothing is clearing`() {
        val section = SourcesSection()

        assertTrue(section.autoUpdateOnLaunch)
        assertFalse(section.isClearingLogins)
    }

    @Test
    fun `settings are not loaded until the preferences have been read`() {
        assertFalse(SettingsUiState().isLoaded)
    }
}
