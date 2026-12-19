package moe.boundless.feature.sources.settings

import moe.boundless.core.model.SourceContentRating
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The switches every source has. They go to the installed list and never reload the source. */
class SourceSettingsSwitchesTest {
    @Test
    fun `turning the source off hides it from browse`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetEnabled(false))

            assertFalse(state.enabled)
            assertFalse(installed.get(SOURCE_ID)!!.enabled)
        }

    @Test
    fun `turning the source back on shows it again`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetEnabled(false))
            send(SourceSettingsEvent.SetEnabled(true))

            assertTrue(state.enabled)
            assertTrue(installed.get(SOURCE_ID)!!.enabled)
        }

    @Test
    fun `always incognito is saved`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetAlwaysIncognito(true))

            assertTrue(state.alwaysIncognito)
            assertTrue(installed.get(SOURCE_ID)!!.alwaysIncognito)
        }

    @Test
    fun `allowing all hosts is saved`() =
        runSourceSettingsTest(source = settingsSource(hosts = listOf("a.example"))) {
            send(SourceSettingsEvent.SetAllowAllHosts(true))

            assertTrue(state.allowAllHosts)
            assertTrue(installed.get(SOURCE_ID)!!.allowAllHosts)
            assertEquals(listOf("a.example"), state.declaredHosts)
        }

    @Test
    fun `a rating override is saved and null goes back to the declared rating`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetRatingOverride(SourceContentRating.Mature))
            assertEquals(SourceContentRating.Mature, state.ratingOverride)
            assertEquals(SourceContentRating.Mature, installed.get(SOURCE_ID)!!.ratingOverride)

            send(SourceSettingsEvent.SetRatingOverride(null))
            assertNull(state.ratingOverride)
            assertNull(installed.get(SOURCE_ID)!!.ratingOverride)
        }

    @Test
    fun `an override leaves the declared rating in the header`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetRatingOverride(SourceContentRating.Restricted))

            assertEquals(SourceContentRating.Safe, state.header?.declaredRating)
        }

    @Test
    fun `the switches never go through the installer`() =
        runSourceSettingsTest {
            send(SourceSettingsEvent.SetEnabled(false))
            send(SourceSettingsEvent.SetAlwaysIncognito(true))
            send(SourceSettingsEvent.SetAllowAllHosts(true))
            send(SourceSettingsEvent.SetRatingOverride(SourceContentRating.Mature))

            assertEquals(emptyList(), installer.settingWrites)
            assertEquals(emptyList(), installer.removals)
        }

    @Test
    fun `a switch changed elsewhere shows at once`() =
        runSourceSettingsTest {
            installed.setEnabled(SOURCE_ID, false)
            settle()

            assertFalse(state.enabled)
        }
}
