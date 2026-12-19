package moe.boundless.kmp.community

import moe.boundless.core.model.SeriesRef
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShareResumeTest {
    private val series = SeriesRef("source", "title")

    @Test
    fun `a request is taken once`() {
        ShareResume.request(series, now = 0)
        assertTrue(ShareResume.take(series, now = 1_000))
        assertFalse(ShareResume.take(series, now = 1_000))
    }

    @Test
    fun `a request older than the window is dropped`() {
        ShareResume.request(series, now = 0)
        assertFalse(ShareResume.take(series, now = 60_000))
    }
}
