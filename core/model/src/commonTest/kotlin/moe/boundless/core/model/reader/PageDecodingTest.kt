package moe.boundless.core.model.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PageDecodingTest {
    private val standard = ReaderBudgets.Standard
    private val side = 8192

    @Test
    fun `an ordinary page decodes whole at the width it is shown`() {
        val plan = PageDecoding.plan(1080, 2400, 1080, standard, side)
        assertEquals(PageDecodePlan.Whole(1080, 2400, 1), plan)
    }

    @Test
    fun `a wide source is scaled down and may be subsampled by a power of two`() {
        val plan = PageDecoding.plan(3000, 4000, 1080, standard, side)
        assertEquals(PageDecodePlan.Whole(1080, 1440, 2), plan)
    }

    @Test
    fun `a narrow page is never enlarged`() {
        val plan = PageDecoding.plan(600, 900, 1080, standard, side)
        assertEquals(PageDecodePlan.Whole(600, 900, 1), plan)
    }

    @Test
    fun `a tall strip page past the byte budget is drawn in tiles`() {
        val plan = PageDecoding.plan(900, 16000, 900, standard, side)
        assertEquals(PageDecodePlan.Tiles(900, 16000, PageDecoding.TILE_SIDE), plan)
    }

    @Test
    fun `a page just inside the byte budget is decoded whole`() {
        // 2048 by 4096 is exactly 32 MB, the Standard ceiling.
        assertIs<PageDecodePlan.Whole>(PageDecoding.plan(2048, 4096, 2048, standard, side))
        assertIs<PageDecodePlan.Tiles>(PageDecoding.plan(2048, 4097, 2048, standard, side))
    }

    @Test
    fun `a narrow page taller than the texture limit is tiled though it is small in bytes`() {
        val plan = PageDecoding.plan(400, 9000, 400, standard, 4096)
        assertIs<PageDecodePlan.Tiles>(plan)
        assertIs<PageDecodePlan.Whole>(PageDecoding.plan(400, 4096, 400, standard, 4096))
    }

    @Test
    fun `a light device tiles sooner`() {
        assertIs<PageDecodePlan.Whole>(PageDecoding.plan(1080, 2400, 1080, standard, side))
        val plan = PageDecoding.plan(1080, 5200, 1080, ReaderBudgets.Light, side)
        assertIs<PageDecodePlan.Tiles>(plan)
    }

    @Test
    fun `sizes that cannot be read are treated as one pixel`() {
        val plan = PageDecoding.plan(0, -5, 0, standard, side)
        assertEquals(PageDecodePlan.Whole(1, 1, 1), plan)
    }

    @Test
    fun `the sample size never leaves the picture narrower than asked`() {
        assertEquals(1, PageDecoding.sampleSize(1080, 1080))
        assertEquals(1, PageDecoding.sampleSize(1500, 1080))
        assertEquals(2, PageDecoding.sampleSize(2160, 1080))
        assertEquals(4, PageDecoding.sampleSize(4400, 1080))
        assertEquals(1, PageDecoding.sampleSize(500, 1080))
    }
}
