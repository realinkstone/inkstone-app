package moe.boundless.core.model.export

import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.downloads.ExportOrder
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportOrderTest {
    private class Saved(
        val id: String,
        val label: String,
    )

    private fun saved(vararg labels: String) = labels.mapIndexed { i, label -> Saved("s$i", label) }

    private fun listed(
        id: String,
        name: String,
        number: Double,
        time: Long? = null,
        volume: String? = null,
    ) = SourceChapter(id, name, number, time, null, volume)

    private fun order(
        items: List<Saved>,
        source: List<SourceChapter>,
    ) = ExportNames.sortByChapterList(items, { it.id }, { it.label }, source).map { it.label }

    @Test
    fun `two comes before seventeen before thirty by the source number`() {
        val items = saved("The Hunt 30", "Aftermath 17", "Start 2")
        val source = listOf(listed("s0", "x", 30.0), listed("s1", "y", 17.0), listed("s2", "z", 2.0))
        assertEquals(listOf("Start 2", "Aftermath 17", "The Hunt 30"), order(items, source))
    }

    @Test
    fun `titled chapters with no number in the label follow the source numbers and not the alphabet`() {
        val items = saved("Zebra", "Apple", "Mango", "Berry")
        val source =
            listOf(listed("s0", "Zebra", 1.0), listed("s1", "Apple", 2.0), listed("s2", "Mango", 12.5), listed("s3", "Berry", 3.0))
        assertEquals(listOf("Zebra", "Apple", "Berry", "Mango"), order(items, source))
    }

    @Test
    fun `a decimal chapter sits between its neighbours`() {
        val items = saved("Chapter 13", "Chapter 12.5", "Chapter 12", "Chapter 2")
        assertEquals(listOf("Chapter 2", "Chapter 12", "Chapter 12.5", "Chapter 13"), order(items, emptyList()))
    }

    @Test
    fun `volumes come first when every chapter names one`() {
        val items = saved("Vol 2 Ch 1", "Vol 1 Ch 10", "Vol 1 Ch 2", "Vol 2 Ch 2")
        assertEquals(listOf("Vol 1 Ch 2", "Vol 1 Ch 10", "Vol 2 Ch 1", "Vol 2 Ch 2"), order(items, emptyList()))
    }

    @Test
    fun `chapters numbered alike by the source go by release time then list place`() {
        val items = saved("Gamma", "Alpha", "Beta")
        val source = listOf(listed("s0", "G", 0.0, time = 300), listed("s1", "A", 0.0, time = 100), listed("s2", "B", 0.0, time = 200))
        assertEquals(listOf("Alpha", "Beta", "Gamma"), order(items, source))
        val undated = listOf(listed("s0", "G", 0.0), listed("s1", "A", 0.0), listed("s2", "B", 0.0))
        assertEquals(listOf("Gamma", "Alpha", "Beta"), order(items, undated))
    }

    @Test
    fun `a chapter the source no longer lists goes by its label number after the listed ones of that number`() {
        val items = saved("Chapter 5", "Gone 3", "Named")
        val source = listOf(listed("s0", "Chapter 5", 5.0), listed("s2", "Named", 4.0))
        assertEquals(listOf("Gone 3", "Named", "Chapter 5"), order(items, source))
    }

    @Test
    fun `chapters with no number anywhere keep the natural label order after numbered ones`() {
        val items = saved("Epilogue", "Chapter 3", "Bonus")
        assertEquals(listOf("Chapter 3", "Bonus", "Epilogue"), order(items, emptyList()))
    }

    @Test
    fun `file numbers pad to four digits and keep decimals`() {
        assertEquals("0002", ExportNames.paddedNumber(2.0))
        assertEquals("0017", ExportNames.paddedNumber(17.0))
        assertEquals("0012.5", ExportNames.paddedNumber(12.5))
        val names = listOf(30.0, 2.0, 17.0, 12.5).map { ExportNames.paddedNumber(it) }
        assertEquals(listOf("0002", "0012.5", "0017", "0030"), names.sorted())
    }

    @Test
    fun `file numbers fall back to the place when a number is missing or repeated`() {
        assertEquals(listOf(2.0, 17.0), ExportNames.fileNumbers(listOf(2.0, 17.0)))
        assertEquals(listOf(1.0, 2.0), ExportNames.fileNumbers(listOf(2.0, null)))
        assertEquals(listOf(1.0, 2.0, 3.0), ExportNames.fileNumbers(listOf(5.0, 5.0, 6.0)))
        assertEquals(listOf(1.0, 2.0), ExportNames.fileNumbers(listOf(9.0, 3.0)))
    }

    private fun arranged(
        order: ExportOrder,
        source: List<SourceChapter>,
        ids: List<String>,
    ) = ExportNames.arranged(ids, order, source) { it }

    @Test
    fun `chapter number order leaves reading order as it is`() {
        val source = listOf(listed("a", "A", 3.0, time = 1), listed("b", "B", 1.0, time = 9))
        assertEquals(listOf("b", "a"), arranged(ExportOrder.ChapterNumber, source, listOf("b", "a")))
    }

    @Test
    fun `release order sorts dated chapters oldest first and an undated one keeps its place`() {
        val source =
            listOf(
                listed("c1", "1", 1.0, time = 300),
                listed("c2", "2", 2.0),
                listed("c3", "3", 3.0, time = 100),
                listed("c4", "4", 4.0, time = 200),
            )
        assertEquals(listOf("c3", "c2", "c4", "c1"), arranged(ExportOrder.ReleaseDate, source, listOf("c1", "c2", "c3", "c4")))
    }

    @Test
    fun `release order with no dates at all stays in reading order`() {
        val source = listOf(listed("c1", "1", 1.0), listed("c2", "2", 2.0))
        assertEquals(listOf("c1", "c2"), arranged(ExportOrder.ReleaseDate, source, listOf("c1", "c2")))
    }

    @Test
    fun `equal release times keep reading order`() {
        val source = listOf(listed("c1", "1", 1.0, time = 5), listed("c2", "2", 2.0, time = 5), listed("c3", "3", 3.0, time = 1))
        assertEquals(listOf("c3", "c1", "c2"), arranged(ExportOrder.ReleaseDate, source, listOf("c1", "c2", "c3")))
    }

    @Test
    fun `source order turns a newest first list round by its numbers`() {
        val source = listOf(listed("c3", "3", 3.0), listed("c2", "2", 2.0), listed("c1", "1", 1.0))
        assertEquals(listOf("c1", "c2", "c3"), arranged(ExportOrder.SourceOrder, source, listOf("c1", "c2", "c3")))
    }

    @Test
    fun `source order turns a newest first list round by its dates when the numbers say nothing`() {
        val source = listOf(listed("x", "X", 0.0, time = 30), listed("y", "Y", 0.0, time = 20), listed("z", "Z", 0.0, time = 10))
        assertEquals(listOf("z", "y", "x"), arranged(ExportOrder.SourceOrder, source, listOf("x", "y", "z")))
    }

    @Test
    fun `source order keeps a list with no hint as listed and puts unlisted chapters last`() {
        val source = listOf(listed("b", "B", 0.0), listed("a", "A", 0.0))
        assertEquals(listOf("b", "a", "gone"), arranged(ExportOrder.SourceOrder, source, listOf("gone", "a", "b")))
    }

    @Test
    fun `no source answer leaves reading order for every order`() {
        for (order in ExportOrder.entries) assertEquals(listOf("b", "a"), ExportNames.arranged(listOf("b", "a"), order, null) { it })
    }
}
