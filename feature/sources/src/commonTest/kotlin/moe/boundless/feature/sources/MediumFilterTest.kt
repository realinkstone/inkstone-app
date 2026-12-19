package moe.boundless.feature.sources

import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals

class MediumFilterTest {
    private fun shown(filter: MediumFilter) = SourceMedium.entries.filter { filter.matches(it) }

    @Test
    fun `all shows every source`() {
        assertEquals(SourceMedium.entries, shown(MediumFilter.All))
    }

    @Test
    fun `comics shows comics and sources that have both`() {
        assertEquals(listOf(SourceMedium.Comics, SourceMedium.Both), shown(MediumFilter.Comics))
    }

    @Test
    fun `novels shows novels and sources that have both`() {
        assertEquals(listOf(SourceMedium.Novel, SourceMedium.Both), shown(MediumFilter.Novels))
    }
}
