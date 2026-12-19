package moe.boundless.core.model.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The double tap pairs of a phone bar: how a layout repairs them, stores them and how a tap picks a tab. */
class TabPairsTest {
    private val everyTab = NavLayout(hidden = emptySet())
    private val bar = everyTab.barTabs()

    @Test
    fun `a stock layout has no pairs`() {
        assertEquals(emptyMap(), NavLayout().pairsFor())
    }

    @Test
    fun `left out tabs sit on their natural host first`() {
        val pairs = everyTab.pairsFor()

        assertEquals(
            mapOf(
                AppTab.History to AppTab.Updates,
                AppTab.Library to AppTab.Upcoming,
                AppTab.More to AppTab.Stats,
                AppTab.Browse to AppTab.Community,
            ),
            pairs,
        )
    }

    @Test
    fun `a tab with no free natural host takes the first free bar tab`() {
        val layout = everyTab.withPair(AppTab.History, AppTab.Stats).withPair(AppTab.More, AppTab.Upcoming)

        val pairs = layout.pairsFor()

        assertEquals(AppTab.Stats, pairs[AppTab.History])
        assertEquals(AppTab.Upcoming, pairs[AppTab.More])
        assertEquals(AppTab.Library, pairs.entries.first { it.value == AppTab.Updates }.key)
        assertEquals(AppTab.Browse, pairs.entries.first { it.value == AppTab.Community }.key)
    }

    @Test
    fun `a stored pair is kept and the rest fill in around it`() {
        val layout = everyTab.withPair(AppTab.More, AppTab.Stats)

        val pairs = layout.pairsFor()

        assertEquals(AppTab.Stats, pairs[AppTab.More])
        assertEquals(AppTab.Updates, pairs[AppTab.History])
        assertEquals(AppTab.Upcoming, pairs[AppTab.Library])
        assertEquals(AppTab.Community, pairs[AppTab.Browse])
        assertEquals(setOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community), pairs.values.toSet())
    }

    @Test
    fun `the choices list natural partners first`() {
        val left = listOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community)

        assertEquals(AppTab.Updates, everyTab.partnerChoices(AppTab.History, left).first())
        assertEquals(listOf(AppTab.Community, AppTab.Updates, AppTab.Upcoming, AppTab.Stats), everyTab.partnerChoices(AppTab.Browse, left))
        assertEquals(AppTab.Stats, everyTab.partnerChoices(AppTab.More, left).first())
        assertEquals(left, everyTab.partnerChoices(AppTab.Search, left))
    }

    @Test
    fun `hiding a host hands its place to its partner`() {
        val layout = everyTab.withHidden(AppTab.History, true)

        assertTrue(AppTab.History !in layout.barTabs())
        assertTrue(AppTab.Updates in layout.barTabs())
        assertEquals(setOf(AppTab.Upcoming, AppTab.Stats, AppTab.Community), layout.leftOut().toSet())
        assertTrue(layout.pairsFor().keys.all { it in layout.barTabs() })
        assertEquals(layout.leftOut().toSet(), layout.pairsFor().values.toSet())
    }

    @Test
    fun `hiding a partner frees its host`() {
        val layout = everyTab.withHidden(AppTab.Updates, true)

        assertTrue(AppTab.Updates !in layout.pairsFor().values)
        assertEquals(layout.leftOut().toSet(), layout.pairsFor().values.toSet())
        assertEquals(
            AppTab.History,
            layout
                .pairsFor()
                .entries
                .first { it.value == AppTab.Upcoming }
                .key,
        )
    }

    @Test
    fun `hiding a tab on a sidebar leaves the order alone`() {
        val layout = everyTab.withHidden(AppTab.History, true, pairCapacity = null)

        assertEquals(everyTab.tabOrder, layout.tabOrder)
    }

    @Test
    fun `every left out tab is reachable whatever is stored`() {
        val layout = NavLayout(hidden = emptySet(), pairs = mapOf(AppTab.Library to AppTab.Library, AppTab.Browse to AppTab.Search))

        assertEquals(layout.leftOut().toSet(), layout.pairsFor().values.toSet())
    }

    @Test
    fun `a stored pair whose partner is on the bar is dropped`() {
        val layout = everyTab.copy(pairs = mapOf(AppTab.Library to AppTab.Browse))

        assertTrue(layout.pairsFor()[AppTab.Library] != AppTab.Browse)
        assertTrue(AppTab.Browse !in layout.pairsFor().values)
    }

    @Test
    fun `a partner is used once`() {
        val layout = everyTab.copy(pairs = mapOf(AppTab.Library to AppTab.Stats, AppTab.Browse to AppTab.Stats))

        val pairs = layout.pairsFor()

        assertEquals(AppTab.Stats, pairs[AppTab.Library])
        assertEquals(4, pairs.values.toSet().size)
    }

    @Test
    fun `a bar with no left out tab has no pairs`() {
        assertEquals(emptyMap(), everyTab.pairsFor(capacity = 9))
    }

    @Test
    fun `setting a pair moves the partner off its old tab`() {
        val layout = everyTab.withPair(AppTab.Library, AppTab.Stats).withPair(AppTab.Browse, AppTab.Stats)

        assertEquals(mapOf(AppTab.Browse to AppTab.Stats), layout.pairs)
    }

    @Test
    fun `clearing a pair removes it`() {
        val layout = everyTab.withPair(AppTab.Library, AppTab.Stats).withPair(AppTab.Library, null)

        assertEquals(emptyMap(), layout.pairs)
    }

    @Test
    fun `choosing a partner that another tab holds swaps the two`() {
        val layout = everyTab.withPairChosen(AppTab.Library, AppTab.Community)

        val pairs = layout.pairsFor()

        assertEquals(AppTab.Community, pairs[AppTab.Library])
        assertEquals(AppTab.Upcoming, pairs[AppTab.Browse])
        assertEquals(setOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community), pairs.values.toSet())
    }

    @Test
    fun `choosing none leaves the tab without a partner and hands the partner on`() {
        val layout = everyTab.withPairChosen(AppTab.Library, null)

        val pairs = layout.pairsFor()

        assertNull(pairs[AppTab.Library])
        assertEquals(AppTab.Upcoming, pairs[AppTab.Search])
        assertEquals(setOf(AppTab.Updates, AppTab.Upcoming, AppTab.Stats, AppTab.Community), pairs.values.toSet())
    }

    @Test
    fun `choosing a tab that is not left out changes nothing`() {
        assertEquals(everyTab, everyTab.withPairChosen(AppTab.Library, AppTab.Browse))
        assertEquals(everyTab, everyTab.withPairChosen(AppTab.Updates, AppTab.Stats))
    }

    @Test
    fun `pairs are stored as names and read back`() {
        val layout = everyTab.withPair(AppTab.Search, AppTab.Community).withPair(AppTab.Library, AppTab.Stats)

        assertEquals(listOf("library:stats", "search:community"), layout.storedPairs)
        val read = NavLayout.ofStored(layout.storedOrder, layout.storedHidden, false, false, false, layout.storedPairs)
        assertEquals(layout.pairs, read.pairs)
    }

    @Test
    fun `damaged stored pairs are dropped`() {
        val read =
            NavLayout.pairsOfNames(
                listOf("nope:stats", "library", "library:library", "library:stats", "browse:stats", "a:b:c", "search:updates"),
            )

        assertEquals(mapOf(AppTab.Library to AppTab.Stats, AppTab.Search to AppTab.Updates), read)
    }

    @Test
    fun `a layout stored before pairs reads with none`() {
        assertEquals(emptyMap(), NavLayout.ofStored(null, null, false, false, false).pairs)
    }

    @Test
    fun `restoring the tabs clears the pairs`() {
        assertEquals(emptyMap(), everyTab.withPair(AppTab.Library, AppTab.Stats).withTabsRestored().pairs)
    }

    @Test
    fun `a layout with a pair is custom`() {
        assertTrue(NavLayout().copy(pairs = mapOf(AppTab.Library to AppTab.Stats)).isCustom)
    }

    @Test
    fun `the slot of the front tab is itself or the tab it is the partner of`() {
        val pairs = mapOf(AppTab.Library to AppTab.Updates, AppTab.Browse to AppTab.Upcoming)

        assertEquals(AppTab.Browse, TabPairs.slotOf(AppTab.Browse, bar, pairs))
        assertEquals(AppTab.Library, TabPairs.slotOf(AppTab.Updates, bar, pairs))
        assertNull(TabPairs.slotOf(AppTab.Updates, bar, emptyMap()))
    }

    @Test
    fun `a slot shows its partner only while the partner is in front`() {
        val pairs = mapOf(AppTab.Library to AppTab.Updates, AppTab.Browse to AppTab.Upcoming)

        assertEquals(AppTab.Updates, TabPairs.shownTab(AppTab.Library, AppTab.Updates, pairs))
        assertEquals(AppTab.Library, TabPairs.shownTab(AppTab.Library, AppTab.Library, pairs))
        assertEquals(AppTab.Browse, TabPairs.shownTab(AppTab.Browse, AppTab.Updates, pairs))
    }

    @Test
    fun `a single tap opens the slot and a double tap its partner`() {
        val pairs = mapOf(AppTab.Library to AppTab.Updates, AppTab.Browse to AppTab.Upcoming)

        assertEquals(AppTab.Library, TabPairs.target(AppTab.Library, false, pairs))
        assertEquals(AppTab.Updates, TabPairs.target(AppTab.Library, true, pairs))
    }

    @Test
    fun `a double tap on a slot with no partner opens the slot`() {
        assertEquals(AppTab.Library, TabPairs.target(AppTab.Library, true, emptyMap()))
    }
}
