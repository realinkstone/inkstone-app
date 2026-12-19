package moe.boundless.core.images

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ImageSizeBucketsTest {
    @Test
    fun `a size rounds up to the next step`() {
        assertEquals(128, ImageSizeBuckets.bucketFor(97))
        assertEquals(128, ImageSizeBuckets.bucketFor(128))
        assertEquals(192, ImageSizeBuckets.bucketFor(129))
    }

    @Test
    fun `nothing or less is the smallest step`() {
        assertEquals(64, ImageSizeBuckets.bucketFor(0))
        assertEquals(64, ImageSizeBuckets.bucketFor(-10))
    }

    @Test
    fun `a size past the ladder is the largest step`() {
        assertEquals(4096, ImageSizeBuckets.bucketFor(5000))
    }

    @Test
    fun `a bucket is never smaller than the size asked`() {
        for (px in 1..4096 step 7) assertTrue(ImageSizeBuckets.bucketFor(px) >= px, "size $px")
    }
}
