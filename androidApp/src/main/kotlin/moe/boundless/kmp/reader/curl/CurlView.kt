package moe.boundless.kmp.reader.curl

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import moe.boundless.core.model.reader.curl.SheetPose
import moe.boundless.core.model.reader.curl.SpineGeometry
import moe.boundless.core.model.reader.curl.SpinePose

/** Draws a page rolling over, from a picture of the page. Transparent where the page has lifted off, so the page below shows. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class CurlView(
    context: Context,
) : View(context) {
    private val shader = RuntimeShader(CurlShader.SOURCE)
    private val spineShader = RuntimeShader(CurlShader.SPINE_SOURCE)
    private val paint = Paint()
    private var pose: SheetPose? = null
    private var spinePose: SpinePose? = null
    private var spineGeometry: SpineGeometry? = null
    private var density = 1f
    private var paper = floatArrayOf(1f, 1f, 1f)
    private var bleed = 0f
    private var page: RectF? = null

    init {
        visibility = GONE
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    /** The picture of the page being turned. It must be the size of this view. */
    fun setSheet(bitmap: Bitmap) {
        shader.setInputShader("page", BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
    }

    /** The pictures of a spread turn: the spread the leaf is on and the one it turns to. Both must be the size of this view. */
    fun setSpread(
        on: Bitmap,
        to: Bitmap,
    ) {
        spineShader.setInputShader("a", BitmapShader(on, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        spineShader.setInputShader("u", BitmapShader(to, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
    }

    /** One frame of a spread turn. [geometry] is in dp and [pixelsPerDp] turns its lengths into this view's pixels. */
    fun showSpine(
        next: SpinePose,
        geometry: SpineGeometry,
        pixelsPerDp: Float,
        bleed: Float,
    ) {
        spinePose = next
        spineGeometry = geometry
        density = pixelsPerDp
        pose = null
        this.bleed = bleed
        invalidate()
    }

    fun show(
        next: SheetPose,
        paper: FloatArray,
        bleed: Float,
        page: RectF?,
    ) {
        spinePose = null
        pose = next
        this.page = page
        this.paper = paper
        this.bleed = bleed
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        spinePose?.let { drawSpine(canvas, it) }
        val p = pose ?: return
        shader.setFloatUniform("size", width.toFloat(), height.toFloat())
        val box = page
        if (box == null) {
            shader.setFloatUniform("box", 0f, 0f, width.toFloat(), height.toFloat())
        } else {
            shader.setFloatUniform("box", box.left, box.top, box.right, box.bottom)
        }
        shader.setFloatUniform("dir", p.dirX.toFloat(), p.dirY.toFloat())
        shader.setFloatUniform("fold", p.fold.toFloat())
        shader.setFloatUniform("radius", p.radius.toFloat())
        shader.setFloatUniform("bleed", bleed)
        shader.setFloatUniform("shadow", p.shadow.toFloat())
        shader.setFloatUniform("paper", paper)
        paint.shader = shader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }

    private fun drawSpine(
        canvas: Canvas,
        p: SpinePose,
    ) {
        val g = spineGeometry ?: return
        val k = density
        val leaf = g.leaf
        spineShader.setFloatUniform("size", width.toFloat(), height.toFloat())
        spineShader.setFloatUniform("spine", (g.spine * k).toFloat())
        spineShader.setFloatUniform(
            "leaf",
            (leaf.left * k).toFloat(),
            (leaf.top * k).toFloat(),
            (leaf.right * k).toFloat(),
            (
                leaf.bottom *
                    k
            ).toFloat(),
        )
        spineShader.setFloatUniform("dir", p.dirX.toFloat(), p.dirY.toFloat())
        spineShader.setFloatUniform("fold", (p.fold * k).toFloat())
        spineShader.setFloatUniform("radius", (p.radius * k).toFloat())
        spineShader.setFloatUniform("bleed", bleed * p.bleed.toFloat())
        spineShader.setFloatUniform("shadow", p.shadow.toFloat())
        paint.shader = spineShader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}
