package moe.boundless.kmp.reader.curl

import android.graphics.Bitmap
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.annotation.RequiresApi

/**
 * A picture of one view, as the GPU draws it: pages are hardware bitmaps, which a software canvas cannot take, so the view is
 * recorded into a render node and drawn by a hardware renderer into an image reader. The answer comes on the main thread a frame or
 * two later, and is null when the picture could not be made.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class ViewSnapshot {
    private val main = Handler(Looper.getMainLooper())
    private var reader: ImageReader? = null
    private var renderer: HardwareRenderer? = null
    private var width = 0
    private var height = 0

    @Suppress("TooGenericExceptionCaught")
    fun capture(
        view: View,
        background: Int,
        done: (Bitmap?) -> Unit,
    ) {
        val w = view.width
        val h = view.height
        if (w <= 0 || h <= 0) return done(null)
        try {
            ensure(w, h)
            val node = RenderNode("curl-sheet")
            node.setPosition(0, 0, w, h)
            val canvas = node.beginRecording(w, h)
            canvas.drawColor(background)
            view.draw(canvas)
            node.endRecording()
            val imageReader = checkNotNull(reader)
            val hardware = checkNotNull(renderer)
            var answered = false

            fun answer(bitmap: Bitmap?) {
                if (answered) return
                answered = true
                imageReader.setOnImageAvailableListener(null, null)
                main.post { done(bitmap) }
            }
            imageReader.setOnImageAvailableListener(
                { source ->
                    val image = source.acquireLatestImage()
                    if (image == null) {
                        answer(null)
                    } else {
                        val copy =
                            try {
                                image.hardwareBuffer?.let { buffer ->
                                    Bitmap.wrapHardwareBuffer(buffer, null)?.copy(Bitmap.Config.HARDWARE, false).also { buffer.close() }
                                }
                            } catch (_: RuntimeException) {
                                null
                            } finally {
                                image.close()
                            }
                        answer(copy)
                    }
                },
                main,
            )
            hardware.setContentRoot(node)
            hardware.createRenderRequest().syncAndDraw()
            // A renderer that never answers must not leave the turn waiting.
            main.postDelayed({ answer(null) }, GIVE_UP_MILLIS)
        } catch (_: RuntimeException) {
            done(null)
        }
    }

    fun release() {
        renderer?.destroy()
        renderer = null
        reader?.close()
        reader = null
    }

    private fun ensure(
        w: Int,
        h: Int,
    ) {
        if (reader != null && width == w && height == h) return
        release()
        width = w
        height = h
        val imageReader =
            ImageReader.newInstance(
                w,
                h,
                PixelFormat.RGBA_8888,
                2,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
            )
        val hardware = HardwareRenderer()
        hardware.setSurface(imageReader.surface)
        reader = imageReader
        renderer = hardware
    }

    private companion object {
        const val GIVE_UP_MILLIS = 600L
    }
}
