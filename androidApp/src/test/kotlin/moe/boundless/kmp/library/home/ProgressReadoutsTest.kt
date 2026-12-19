package moe.boundless.kmp.library.home

import moe.boundless.core.model.library.LibraryProgressReadout
import moe.boundless.kmp.R
import moe.boundless.kmp.library.libraryCard
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ProgressReadoutsTest {
    private val half = ReadoutProgress(read = 5, known = 10, permille = 500)

    @Test
    fun `progress needs a known chapter total`() {
        assertNull(ProgressReadouts.of(libraryCard(known = null, permille = 500)))
        assertNull(ProgressReadouts.of(libraryCard(known = 0, permille = 500)))
    }

    @Test
    fun `progress needs a progress value`() {
        assertNull(ProgressReadouts.of(libraryCard(known = 10, permille = null)))
    }

    @Test
    fun `progress reads the finished chapters and the total`() {
        val progress = assertNotNull(ProgressReadouts.of(libraryCard(known = 10, read = 4, permille = 450)))
        assertEquals(ReadoutProgress(read = 4, known = 10, permille = 450), progress)
    }

    @Test
    fun `finished chapters never pass the total`() {
        val progress = assertNotNull(ProgressReadouts.of(libraryCard(known = 10, read = 14, permille = 1000)))
        assertEquals(10, progress.read)
    }

    @Test
    fun `percent read rounds down so only a finished title reads 100`() {
        assertEquals(99, ReadoutProgress(read = 9, known = 10, permille = 999).percentRead)
        assertEquals(100, ReadoutProgress(read = 10, known = 10, permille = 1000).percentRead)
        assertEquals(29, ReadoutProgress(read = 2, known = 10, permille = 295).percentRead)
    }

    @Test
    fun `percent left is what percent read leaves`() {
        assertEquals(71, ReadoutProgress(read = 2, known = 10, permille = 295).percentLeft)
        assertEquals(0, ReadoutProgress(read = 10, known = 10, permille = 1000).percentLeft)
    }

    @Test
    fun `chapters left is the total minus the finished ones`() {
        assertEquals(5, half.chaptersLeft)
    }

    @Test
    fun `the bar fills by the permille`() {
        assertEquals(0.5f, half.fraction)
    }

    @Test
    fun `the off readout has no label`() {
        assertNull(ProgressReadouts.label(half, LibraryProgressReadout.None, short = false))
    }

    @Test
    fun `percent read says the percent`() {
        val label = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.PercentRead, short = false))
        assertEquals(R.string.library_readout_percent_read, label.res)
        assertEquals(50, label.first)
    }

    @Test
    fun `percent left says left unless it is short`() {
        val long = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.PercentLeft, short = false))
        val short = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.PercentLeft, short = true))
        assertEquals(R.string.library_readout_percent_left, long.res)
        assertEquals(R.string.library_readout_percent_left_short, short.res)
        assertEquals(50, long.first)
        assertEquals(50, short.first)
    }

    @Test
    fun `chapters read says read of total unless it is short`() {
        val long = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.ChaptersRead, short = false))
        val short = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.ChaptersRead, short = true))
        assertEquals(R.string.library_readout_chapters_read, long.res)
        assertEquals(5, long.first)
        assertEquals(10, long.second)
        assertEquals(R.string.library_readout_chapters_read_short, short.res)
        assertEquals(5, short.first)
    }

    @Test
    fun `chapters left says the count left unless it is short`() {
        val long = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.ChaptersLeft, short = false))
        val short = assertNotNull(ProgressReadouts.label(half, LibraryProgressReadout.ChaptersLeft, short = true))
        assertEquals(R.string.library_readout_chapters_left, long.res)
        assertEquals(R.string.library_readout_chapters_left_short, short.res)
        assertEquals(5, long.first)
        assertEquals(5, short.first)
    }
}
