package moe.boundless.feature.sources.settings

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Opening a source's settings: the header, the switches, the phase and the trace. */
class SourceSettingsLoadTest {
    @Test
    fun `the screen is loading until the stores have been read`() =
        runSourceSettingsTest(settle = false) {
            assertEquals(SettingsPhase.Loading, state.phase)
            assertNull(state.header)

            settle()

            assertEquals(SettingsPhase.Ready, state.phase)
        }

    @Test
    fun `the header comes from the installed source`() =
        runSourceSettingsTest(
            source =
                testInstalled(id = SOURCE_ID, name = "Some Source", version = "2.3.0", website = SITE, rating = SourceContentRating.Mature)
                    .copy(language = "en", description = "Reads things.", iconUrl = "https://cdn.example/icon.png"),
        ) {
            val header = assertNotNull(state.header)

            assertEquals(SOURCE_ID, header.id)
            assertEquals("Some Source", header.name)
            assertEquals("2.3.0", header.version)
            assertEquals("en", header.language)
            assertEquals("Reads things.", header.description)
            assertEquals(ImageRef(url = "https://cdn.example/icon.png", sourceId = SOURCE_ID), header.icon)
            assertEquals(SourceContentRating.Mature, header.declaredRating)
            assertEquals(SITE, header.website)
        }

    @Test
    fun `a source with no icon has no icon reference`() =
        runSourceSettingsTest {
            assertNull(assertNotNull(state.header).icon)
        }

    @Test
    fun `the switches come from the installed source`() =
        runSourceSettingsTest(source = settingsSource(hosts = listOf("a.example", "b.example"))) {
            installed.setEnabled(SOURCE_ID, false)
            installed.setAlwaysIncognito(SOURCE_ID, true)
            installed.setAllowAllHosts(SOURCE_ID, true)
            installed.setRatingOverride(SOURCE_ID, SourceContentRating.Restricted)
            settle()

            assertFalse(state.enabled)
            assertTrue(state.alwaysIncognito)
            assertTrue(state.allowAllHosts)
            assertEquals(SourceContentRating.Restricted, state.ratingOverride)
            assertEquals(listOf("a.example", "b.example"), state.declaredHosts)
        }

    @Test
    fun `a fresh source has its switches at their defaults`() =
        runSourceSettingsTest {
            assertTrue(state.enabled)
            assertFalse(state.alwaysIncognito)
            assertFalse(state.allowAllHosts)
            assertNull(state.ratingOverride)
            assertEquals(emptyList(), state.declaredHosts)
        }

    @Test
    fun `a source that is not installed closes the screen`() =
        runSourceSettingsTest(source = null) {
            assertEquals(SettingsPhase.Removed, state.phase)
            assertNull(state.header)
            assertNull(state.navRequest)
        }

    @Test
    fun `a source that leaves the installed list closes the screen`() =
        runSourceSettingsTest {
            installed.remove(SOURCE_ID)
            settle()

            assertEquals(SettingsPhase.Removed, state.phase)
            assertNull(state.header)
            assertEquals(emptyList(), state.groups)
        }

    @Test
    fun `the first load is traced`() =
        runSourceSettingsTest(settle = false) {
            assertEquals(listOf("begin screen.sourceSettings.load"), tracer.events)

            settle()

            assertEquals(listOf("begin screen.sourceSettings.load", "end screen.sourceSettings.load"), tracer.events)
        }

    @Test
    fun `leaving before the first state still ends the span`() =
        runSourceSettingsTest(settle = false) {
            leave()

            assertEquals(listOf("begin screen.sourceSettings.load", "end screen.sourceSettings.load"), tracer.events)
        }

    @Test
    fun `the state is rendered on the default lane`() =
        runSourceSettingsTest {
            assertTrue(defaultLane.dispatched > 0)
        }
}
