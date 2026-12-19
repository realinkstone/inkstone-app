package moe.boundless.data.library.backup.history

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryLedgerTest {
    private fun key(
        manga: String,
        chapter: String = "c1",
    ) = HistoryKey("ext", manga, chapter)

    private fun ledger(vararg stored: Pair<HistoryKey, Long>) = HistoryLedger(stored.toList())

    @Test
    fun `a record is judged against the rows here and the records before it`() {
        val ledger = ledger(key("a") to 100L)

        assertEquals(HistoryVerdict.Keep, ledger.judge(row("a", at = 100L)))
        assertEquals(HistoryVerdict.Keep, ledger.judge(row("a", at = 99L)))
        assertEquals(HistoryVerdict.Replace, ledger.judge(row("a", at = 101L)))
        assertEquals(HistoryVerdict.Keep, ledger.judge(row("a", at = 101L)))
        assertEquals(HistoryVerdict.Add, ledger.judge(row("b")))
        assertEquals(HistoryVerdict.Keep, ledger.judge(row("b", at = 100L)))
        assertEquals(HistoryVerdict.Replace, ledger.judge(row("b", at = 101L)))
    }

    @Test
    fun `a record without a chapter is unreadable and changes nothing`() {
        val ledger = ledger()

        assertEquals(HistoryVerdict.Unreadable, ledger.judge(row("a", chapter = NO_CHAPTER_ID)))
        assertEquals(HistoryVerdict.Add, ledger.judge(row("a")))
    }

    @Test
    fun `the same chapter of two titles or two chapters of one title are different rows`() {
        val ledger = ledger(key("a", "c1") to 5L)

        assertEquals(HistoryVerdict.Add, ledger.judge(row("a", chapter = "c2")))
        assertEquals(HistoryVerdict.Add, ledger.judge(row("b", chapter = "c1")))
        assertEquals(HistoryVerdict.Add, ledger.judge(row("a", chapter = "c1", source = "other")))
    }

    @Test
    fun `nothing is cut while the rows fit`() {
        val ledger = ledger(key("a") to 1L, key("b") to 2L)
        ledger.judge(row("c"))

        val cut = ledger.cut(3)

        assertTrue(cut.local.isEmpty() && cut.incoming.isEmpty())
    }

    @Test
    fun `the cut takes the oldest rows and splits them by where they came from`() {
        val ledger = ledger(key("old") to 1L, key("mid") to 50L, key("new") to 90L)
        ledger.judge(row("fresh", at = 100L))
        ledger.judge(row("stale", at = 2L))

        val cut = ledger.cut(3)

        assertEquals(listOf(key("old")), cut.local)
        assertEquals(listOf(key("stale")), cut.incoming)
    }

    @Test
    fun `every record of a key the cap drops is taken back`() {
        val ledger = ledger(key("high") to 100L)
        ledger.judge(row("low", at = 1L))
        ledger.judge(row("low", at = 2L))
        ledger.judge(row("low", at = 2L))
        ledger.judge(row("low", at = 1L))

        val dropped = ledger.cut(1).dropped

        assertEquals(1, dropped.adds)
        assertEquals(1, dropped.replaces)
        assertEquals(2, dropped.keeps)
        assertEquals(4, dropped.total)
    }

    @Test
    fun `a tie is broken by source manga and chapter in that order`() {
        val ledger =
            ledger(
                HistoryKey("b", "a", "a") to 5L,
                HistoryKey("a", "b", "a") to 5L,
                HistoryKey("a", "a", "b") to 5L,
                HistoryKey("a", "a", "a") to 5L,
            )

        val cut = ledger.cut(1)

        assertEquals(listOf(HistoryKey("a", "a", "b"), HistoryKey("a", "b", "a"), HistoryKey("b", "a", "a")), cut.local)
    }

    @Test
    fun `a replaced local row that the cap pushes out still counts as local`() {
        val ledger = ledger(key("a") to 1L, key("b") to 90L)
        ledger.judge(row("a", at = 5L))
        ledger.judge(row("c", at = 100L))

        val cut = ledger.cut(2)

        assertEquals(listOf(key("a")), cut.local)
        assertTrue(cut.incoming.isEmpty())
    }

    @Test
    fun `touched titles are what changed and survived plus what the cap removed`() {
        val ledger = ledger(key("kept") to 50L, key("replaced") to 10L, key("pushed") to 1L)
        ledger.judge(row("replaced", at = 60L))
        ledger.judge(row("added", at = 70L))
        ledger.judge(row("dropped", at = 0L))
        val cut = ledger.cut(3)

        val touched = ledger.touchedSeries(cut).map { it.mangaId }.toSet()

        assertEquals(setOf("replaced", "added", "pushed"), touched)
    }
}
