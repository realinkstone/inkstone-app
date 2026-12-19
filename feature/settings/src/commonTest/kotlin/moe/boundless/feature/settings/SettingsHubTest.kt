package moe.boundless.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** The More hub: Sources, Navigation, Library Updates and Appearance are pages reached from the Settings tab, not tabs of their own. */
class SettingsHubTest {
    @Test
    fun `a fresh hub asks for no navigation`() =
        runSettingsTest {
            assertNull(state.navRequest)
        }

    @Test
    fun `each row asks for its own page`() =
        runSettingsTest {
            send(SettingsEvent.OpenRow(SettingsRow.Sources))
            assertEquals(SettingsDestination.Sources, state.navRequest?.destination)

            send(SettingsEvent.OpenRow(SettingsRow.Navigation))
            assertEquals(SettingsDestination.Navigation, state.navRequest?.destination)

            send(SettingsEvent.OpenRow(SettingsRow.LibraryUpdates))
            assertEquals(SettingsDestination.LibraryUpdates, state.navRequest?.destination)

            send(SettingsEvent.OpenRow(SettingsRow.Appearance))
            assertEquals(SettingsDestination.Appearance, state.navRequest?.destination)
        }

    @Test
    fun `every row opens a destination of its own`() =
        runSettingsTest {
            val destinations =
                SettingsRow.entries.map { row ->
                    send(SettingsEvent.OpenRow(row))
                    state.navRequest?.destination
                }

            assertEquals(SettingsRow.entries.size, destinations.toSet().size)
            assertFalse(destinations.contains(null))
        }

    @Test
    fun `opening the same row twice is two requests`() =
        runSettingsTest {
            send(SettingsEvent.OpenRow(SettingsRow.Sources))
            val first = state.navRequest!!.id
            send(SettingsEvent.NavHandled(first))
            send(SettingsEvent.OpenRow(SettingsRow.Sources))

            assertEquals(first + 1, state.navRequest?.id)
        }

    @Test
    fun `a request stays until its own id is handled`() =
        runSettingsTest {
            send(SettingsEvent.OpenRow(SettingsRow.Navigation))
            val id = state.navRequest!!.id

            send(SettingsEvent.NavHandled(id + 1))
            assertEquals(id, state.navRequest?.id)

            send(SettingsEvent.NavHandled(id))
            assertNull(state.navRequest)
        }

    @Test
    fun `opening a row leaves the settings alone`() =
        runSettingsTest {
            val before = state.content

            send(SettingsEvent.OpenRow(SettingsRow.LibraryUpdates))

            assertEquals(before, state.content)
            assertNull(state.message)
        }
}
