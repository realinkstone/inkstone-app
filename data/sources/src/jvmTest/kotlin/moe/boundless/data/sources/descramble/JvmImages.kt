package moe.boundless.data.sources.descramble

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Picture helpers the JVM tests share. They use ImageIO directly, so they do not rely on the codec they check. */
internal object JvmImages {
    fun rgbImage(raster: Raster): BufferedImage {
        val image = BufferedImage(raster.width, raster.height, BufferedImage.TYPE_INT_RGB)
        image.setRGB(0, 0, raster.width, raster.height, raster.pixels, 0, raster.width)
        return image
    }

    /** [raster] as an 8 bit grey image, taking the low byte of every pixel as its level. */
    fun greyImage(raster: Raster): BufferedImage {
        val image = BufferedImage(raster.width, raster.height, BufferedImage.TYPE_BYTE_GRAY)
        for (y in 0 until raster.height) {
            for (x in 0 until raster.width) image.raster.setSample(x, y, 0, raster.pixels[y * raster.width + x] and 0xFF)
        }
        return image
    }

    fun encode(
        image: BufferedImage,
        format: String,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        check(ImageIO.write(image, format, out)) { "no $format writer" }
        return out.toByteArray()
    }

    fun png(raster: Raster): ByteArray = encode(rgbImage(raster), "png")

    fun greyPng(raster: Raster): ByteArray = encode(greyImage(raster), "png")
}
