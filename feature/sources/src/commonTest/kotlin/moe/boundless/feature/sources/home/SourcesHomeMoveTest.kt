package moe.boundless.feature.sources.home

import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.sources.MediumFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SourcesHomeMoveTest {
    private fun abc() = listOf(source("a"), source("b"), source("c"))

    @Test
    fun `moving down swaps with the next source and writes the whole order`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.Move("a", MoveDirection.Down))

            assertEquals(listOf(listOf("b", "a", "c")), installedStore.orders)
            assertEquals(listOf("b", "a", "c"), listedIds)
        }

    @Test
    fun `moving up swaps with the previous source`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.Move("c", MoveDirection.Up))

            assertEquals(listOf("a", "c", "b"), listedIds)
        }

    @Test
    fun `the first source cannot move up and the last cannot move down`() =
        runHomeTest(installed = abc()) {
            val items = state.installed

            assertFalse(items.first().canMoveUp)
            assertTrue(items.first().canMoveDown)
            assertTrue(items.last().canMoveUp)
            assertFalse(items.last().canMoveDown)
            assertTrue(items[1].canMoveUp && items[1].canMoveDown)
        }

    @Test
    fun `a move past an end is ignored`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.Move("a", MoveDirection.Up))
            send(SourcesHomeEvent.Move("c", MoveDirection.Down))

            assertTrue(installedStore.orders.isEmpty())
            assertEquals(listOf("a", "b", "c"), listedIds)
        }

    @Test
    fun `moving a source that is not listed is ignored`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.Move("missing", MoveDirection.Down))

            assertTrue(installedStore.orders.isEmpty())
        }

    @Test
    fun `a move inside a filter swaps with the neighbor the filter shows and leaves the hidden source in its place`() =
        runHomeTest(
            installed =
                listOf(
                    testInstalled(id = "a", medium = SourceMedium.Comics),
                    testInstalled(id = "n", medium = SourceMedium.Novel),
                    testInstalled(id = "b", medium = SourceMedium.Comics),
                ),
        ) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Comics))

            assertEquals(listOf("a", "b"), listedIds)
            assertTrue(state.installed.first().canMoveDown)

            send(SourcesHomeEvent.Move("a", MoveDirection.Down))

            assertEquals(listOf(listOf("b", "n", "a")), installedStore.orders)
            assertEquals(listOf("b", "a"), listedIds)
        }

    @Test
    fun `the ends of the filtered list are the ends for the flags`() =
        runHomeTest(
            installed =
                listOf(
                    testInstalled(id = "a", medium = SourceMedium.Comics),
                    testInstalled(id = "n", medium = SourceMedium.Novel),
                    testInstalled(id = "b", medium = SourceMedium.Comics),
                ),
        ) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Comics))

            assertFalse(state.installed.first().canMoveUp)
            assertFalse(state.installed.last().canMoveDown)

            send(SourcesHomeEvent.Move("b", MoveDirection.Down))

            assertTrue(installedStore.orders.isEmpty())
        }

    @Test
    fun `a pinned source cannot move below an unpinned one and the flags say so`() =
        runHomeTest(installed = listOf(source("a", pinned = true), source("b", pinned = true), source("c"), source("d"))) {
            val byId = state.installed.associateBy { it.id }

            assertTrue(byId.getValue("a").canMoveDown)
            assertFalse(byId.getValue("b").canMoveDown)
            assertFalse(byId.getValue("c").canMoveUp)
            assertTrue(byId.getValue("c").canMoveDown)
            assertFalse(byId.getValue("d").canMoveDown)

            send(SourcesHomeEvent.Move("b", MoveDirection.Down))
            send(SourcesHomeEvent.Move("c", MoveDirection.Up))

            assertTrue(installedStore.orders.isEmpty())
            assertEquals(listOf("a", "b", "c", "d"), listedIds)
        }

    @Test
    fun `a single pinned source has nowhere to move`() =
        runHomeTest(installed = listOf(source("a", pinned = true), source("b"))) {
            val items = state.installed

            assertFalse(items.first().canMoveUp || items.first().canMoveDown)
            assertFalse(items.last().canMoveUp)
        }

    @Test
    fun `a move inside the pinned group works`() =
        runHomeTest(installed = listOf(source("a", pinned = true), source("b", pinned = true), source("c"))) {
            send(SourcesHomeEvent.Move("a", MoveDirection.Down))

            assertEquals(listOf("b", "a", "c"), listedIds)
        }

    @Test
    fun `unpinning a source is the unpin action of a tile`() =
        runHomeTest(installed = layoutSources()) {
            assertTrue(state.installed.first { it.id == "inst-two" }.pinned)

            send(SourcesHomeEvent.TogglePinned("inst-two"))

            assertFalse(state.installed.first { it.id == "inst-two" }.pinned)
            assertEquals(listOf("inst-one", "inst-two", "inst-three"), listedIds)

            send(SourcesHomeEvent.TogglePinned("inst-two"))

            assertTrue(state.installed.first { it.id == "inst-two" }.pinned)
        }

    @Test
    fun `pinning a source lists it first`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.TogglePinned("c"))

            assertEquals(listOf("c", "a", "b"), listedIds)
            assertTrue(state.installed.first().pinned)
        }

    @Test
    fun `pinning a source that is not installed does nothing`() =
        runHomeTest(installed = abc()) {
            send(SourcesHomeEvent.TogglePinned("missing"))

            assertEquals(listOf("a", "b", "c"), listedIds)
            assertTrue(state.installed.none { it.pinned })
        }
}
