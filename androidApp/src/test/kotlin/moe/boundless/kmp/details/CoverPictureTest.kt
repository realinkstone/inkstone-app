package moe.boundless.kmp.details

import android.media.ExifInterface
import kotlin.test.Test
import kotlin.test.assertEquals

/** The arithmetic of turning a picked picture into a cover: how far to subsample, what size to end at and how far to turn it. */
class CoverPictureTest {
    @Test
    fun `a narrow picture is not subsampled`() {
        assertEquals(1, CoverPicture.sampleSize(800))
        assertEquals(1, CoverPicture.sampleSize(1200))
        assertEquals(1, CoverPicture.sampleSize(2399))
    }

    @Test
    fun `a wide picture is subsampled by the largest power of two that keeps it wide enough`() {
        assertEquals(2, CoverPicture.sampleSize(2400))
        assertEquals(2, CoverPicture.sampleSize(4000))
        assertEquals(4, CoverPicture.sampleSize(4800))
        assertEquals(8, CoverPicture.sampleSize(9600))
    }

    @Test
    fun `a picture wider than the cap is scaled to it and keeps its shape`() {
        assertEquals(1200 to 1800, CoverPicture.fit(2400, 3600))
        assertEquals(1200 to 675, CoverPicture.fit(1920, 1080))
    }

    @Test
    fun `a picture not wider than the cap keeps its size`() {
        assertEquals(800 to 1200, CoverPicture.fit(800, 1200))
        assertEquals(1200 to 1200, CoverPicture.fit(1200, 1200))
    }

    @Test
    fun `a very flat picture keeps at least one row`() {
        assertEquals(1200 to 1, CoverPicture.fit(1_200_000, 1))
    }

    @Test
    fun `the exif orientation says how far to turn`() {
        assertEquals(0, CoverPicture.degrees(ExifInterface.ORIENTATION_NORMAL))
        assertEquals(90, CoverPicture.degrees(ExifInterface.ORIENTATION_ROTATE_90))
        assertEquals(180, CoverPicture.degrees(ExifInterface.ORIENTATION_ROTATE_180))
        assertEquals(270, CoverPicture.degrees(ExifInterface.ORIENTATION_ROTATE_270))
        assertEquals(0, CoverPicture.degrees(0))
    }
}
