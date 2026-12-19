package moe.boundless.kmp.reader.comic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.StaticLayout
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import moe.boundless.core.model.reader.PageFit
import moe.boundless.core.model.reader.PageHalf
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.core.model.translation.PageTranslation
import moe.boundless.core.model.translation.Plate
import moe.boundless.core.model.translation.TextRect
import moe.boundless.core.model.translation.TranslationPlates
import kotlin.math.max
import kotlin.math.min

/** How a page draws its picture: the fit in its box, the crop, the colour filter, the turn and the colour behind it. */
internal data class PagePresentation(
    val fit: PageFit = PageFit.FitWidth,
    /** The height of a page that pans, or null. */
    val panHeight: Double? = null,
    val crop: CropDraw? = null,
    val colorFilter: ColorFilter? = null,
    val rotated: Boolean = false,
    /** The colour under this page alone (Automatic background in a strip), or null to leave the reader's. */
    val backdrop: Int? = null,
    /** The ink of the placeholder, the progress ring and the error line. */
    val ink: Int = Color.WHITE,
    /** Where a picture narrower than its box sits across it: 0 against the left edge, 1 against the right. A spread pushes its pages to the spine. */
    val align: Float = 0.5f,
    /** The part of the picture shown: all of it, or one half of a wide page that was split. */
    val half: PageHalf = PageHalf.Whole,
)

/**
 * One page picture (ADR 0016): a `View`, not an `ImageView`, that owns either one bitmap or a set of tiles and draws them under the
 * zoom matrix. It also draws its own states: a progress ring while it loads and an error line with Retry when it failed, so a
 * row never needs a second view. It reports nothing by itself; the renderer sets what it shows and reads what it needs.
 */
internal class PageView(
    context: Context,
) : View(context),
    ZoomTarget {
    private enum class Phase { Idle, Loading, Failed, Ready }

    private val density = resources.displayMetrics.density
    private val scaledDensity = density * resources.configuration.fontScale
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val strokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = STROKE_DP * density
        }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val skeletonPaint = Paint()
    private val matrix = Matrix()
    private val inverse = Matrix()
    private val cropMatrix = Matrix()
    private val drawRect = RectF()
    private val scratch = RectF()
    private val glyph = Path()
    private val retryRect = RectF()

    private val plateText = PlateText()
    private val plateFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val plateRect = RectF()
    private var translation: PageTranslation? = null
    private var translationHidden = false
    private var plates: List<Pair<Plate, StaticLayout>> = emptyList()
    private var platesKey: List<Any?>? = null
    private var workingSince = 0L

    private var phase = Phase.Idle
    private var bitmap: Bitmap? = null
    private var tiles: TilePage? = null
    private var sourceW = 0
    private var sourceH = 0
    private var errorText = ""
    private var retryText = ""
    private var loadedBytes = -1L
    private var totalBytes: Long? = null
    private var readout = ""
    private var tileLevels: List<List<TileSpec>> = emptyList()
    private var tileScale = 1.0
    private var tileDest = FrameRect(0.0, 0.0, 0.0, 0.0)

    /** What the page looks like. Setting it redraws. */
    var presentation: PagePresentation = PagePresentation()
        set(value) {
            if (field == value) return
            field = value
            refreshTiles()
            invalidate()
        }

    /** The zoom of a paged page, in its own box. The strip zooms its whole list and leaves this at identity. */
    override var zoom: ZoomTransform = ZoomTransform.Identity
        set(value) {
            if (field == value) return
            field = value
            refreshTiles()
            invalidate()
        }

    /** What part of this view is on screen, in its own pixels. Null means all of it. The strip fills it in; tiles are cut from it. */
    var visibleBounds: (() -> RectF?)? = null

    /** True while a wide page's automatic zoom holds it still, because Pan Wide Images is off. A pinch lets go of the lock. */
    override var panLocked: Boolean = false

    override val view: View get() = this

    /** Called when the Retry button of a failed page is pressed. */
    var onRetry: (() -> Unit)? = null

    /** The pixels of the picture's own size once known, or null before. */
    val sourceSize: PageDims? get() = if (sourceW > 0 && sourceH > 0) PageDims(sourceW, sourceH) else null

    /** Where the picture itself is drawn, in this view's pixels: the page without the backdrop around it. Null until it is drawn. */
    fun pictureBounds(): RectF? {
        if (phase != Phase.Ready || width <= 0 || height <= 0) return null
        val pres = presentation
        val rect =
            when {
                bitmap != null -> {
                    destination(pres, sourceW.toDouble(), sourceH.toDouble())
                }

                tiles != null -> {
                    PageFrames.dest(
                        pres.fit,
                        sourceW.toDouble(),
                        sourceH.toDouble(),
                        width.toDouble(),
                        height.toDouble(),
                        pres.panHeight,
                    )
                }

                else -> {
                    return null
                }
            }
        val out = RectF(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
        val drawn = Matrix()
        contentMatrix(drawn)
        if (pres.rotated) drawn.preRotate(QUARTER_TURN, width / 2f, height / 2f)
        drawn.mapRect(out)
        return if (out.intersect(0f, 0f, width.toFloat(), height.toFloat())) out else null
    }

    /** Live Translation is asking for this page: a thin line runs along its top edge until the answer comes. */
    var translationWorking: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            workingSince = SystemClock.uptimeMillis()
            invalidate()
        }

    /** The translated bubbles to draw over the picture, or null for none; [hidden] peeks at the original beneath. */
    fun showTranslation(
        value: PageTranslation?,
        hidden: Boolean,
    ) {
        if (translation === value && translationHidden == hidden) return
        translation = value
        translationHidden = hidden
        platesKey = null
        invalidate()
    }

    /** Whether a picture is shown. */
    val isReady: Boolean get() = phase == Phase.Ready

    /** Whether the progress ring is showing, so the renderer can keep it turning. */
    val isLoading: Boolean get() = phase == Phase.Loading

    /** Whether the page is on the error line. */
    val isFailed: Boolean get() = phase == Phase.Failed

    /** Whether the page is drawn from tiles. */
    val isTiled: Boolean get() = tiles != null

    /** Lets go of the tiled page without freeing it, so the binder can keep it for a scroll back. */
    fun detachTiles(): TilePage? {
        val page = tiles ?: return null
        tiles = null
        tileLevels = emptyList()
        return page
    }

    /** Back to nothing: drops the picture and frees the tiles. */
    fun reset() {
        phase = Phase.Idle
        bitmap = null
        tiles?.release()
        tiles = null
        tileLevels = emptyList()
        sourceW = 0
        sourceH = 0
        zoom = ZoomTransform.Identity
        invalidate()
    }

    /** The ring while the page loads. */
    fun showLoading() {
        reset()
        phase = Phase.Loading
        loadedBytes = -1L
        totalBytes = null
        readout = ""
        invalidate()
    }

    /**
     * How much of the picture has come: the ring fills to the share and a line under it says "120 KB / 1.4 MB", or only what has come
     * while the host sent no length. Nothing happens once the page stopped loading.
     */
    fun showProgress(
        loaded: Long,
        total: Long?,
    ) {
        if (phase != Phase.Loading || loaded < loadedBytes) return
        loadedBytes = loaded
        totalBytes = total
        readout = PageTransfer.readout(loaded, total)
        invalidate()
    }

    /** The error line, with [message] and a Retry button named [retry]. */
    fun showError(
        message: String,
        retry: String,
    ) {
        reset()
        phase = Phase.Failed
        errorText = message
        retryText = retry
        invalidate()
    }

    /** One decoded bitmap of a picture whose own size is [width] by [height]. */
    fun showBitmap(
        decoded: Bitmap,
        width: Int,
        height: Int,
    ) {
        tiles?.release()
        tiles = null
        bitmap = decoded
        sourceW = width
        sourceH = height
        phase = Phase.Ready
        invalidate()
    }

    /** A tall picture drawn from [page]'s tiles. */
    fun showTiles(page: TilePage) {
        bitmap = null
        tiles?.release()
        tiles = page
        sourceW = page.sourceWidth
        sourceH = page.sourceHeight
        phase = Phase.Ready
        refreshTiles()
        invalidate()
    }

    /** Whether the point ([x], [y]) of this view is on the Retry button. */
    fun isOnRetry(
        x: Float,
        y: Float,
    ): Boolean = phase == Phase.Failed && retryRect.contains(x, y)

    /**
     * Works out which tiles the part on screen needs and asks for the ones that are missing. The renderer calls it when the page
     * scrolls, zooms or changes size; a page with no tiles does nothing.
     */
    fun refreshTiles() {
        val page = tiles ?: return
        if (width <= 0 || height <= 0) return
        val pres = presentation
        val dest =
            PageFrames.dest(
                pres.fit,
                page.sourceWidth.toDouble(),
                page.sourceHeight.toDouble(),
                width.toDouble(),
                height.toDouble(),
                pres.panHeight,
            )
        val scale = dest.width / page.sourceWidth
        val visible = visibleBounds?.invoke() ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
        // The part of the view that shows, taken back through the zoom and the crop to the page's own drawn pixels.
        contentMatrix(matrix)
        if (!matrix.invert(inverse)) return
        scratch.set(visible)
        scratch.intersect(0f, 0f, width.toFloat(), height.toFloat())
        if (scratch.isEmpty) {
            tileLevels = emptyList()
            return
        }
        inverse.mapRect(scratch)
        val page0 = FrameRect(scratch.left - dest.left, scratch.top - dest.top, scratch.right - dest.left, scratch.bottom - dest.top)
        val effective = dest.width * zoom.scale * (pres.crop?.scale ?: 1.0)
        val level = TilePlan.level(page.sourceWidth, effective)
        val margin = (TILE_MARGIN_DP * density).toDouble()
        val levels = ArrayList<List<TileSpec>>()
        var coarse = level
        var steps = 0
        // A page decoded whole cuts any tile at once, so only its sharp tiles are asked for and nothing blurry is drawn first.
        val decoded = page.isDecoded
        val coarseLevels = if (decoded) 1 else COARSE_LEVELS
        while (steps < coarseLevels) {
            val wanted = TilePlan.visible(page.sourceWidth, page.sourceHeight, coarse, scale, page0, if (steps == 0) margin else 0.0)
            levels += wanted
            coarse *= 2
            steps += 1
            if (TilePlan.span(coarse) >= maxOf(page.sourceWidth, page.sourceHeight) * 2) break
        }
        tileLevels = levels.asReversed()
        // The coarse levels are asked for too, coarsest first: they are small and quick, and they are what shows while the sharp tiles
        // decode, and when the reader scrolls back up over a page whose sharp tiles were let go.
        if (!decoded) page.requestPlaceholder { invalidate() }
        // A tile that scrolled out of view is not decoded for nobody: it would queue ahead of the ones on screen.
        page.keepOnly(tileLevels.flatMapTo(HashSet()) { level -> level.map { it.key } })
        for (level in tileLevels) for (tile in level) if (page.cached(tile) == null) page.request(tile) { invalidate() }
        tileScale = scale
        tileDest = dest
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        refreshTiles()
    }

    override fun onDraw(canvas: Canvas) {
        val pres = presentation
        pres.backdrop?.let { canvas.drawColor(it) }
        when (phase) {
            Phase.Idle -> {}

            Phase.Loading -> {
                drawSkeleton(canvas, pres.ink)
                drawRing(canvas, pres.ink)
            }

            Phase.Failed -> {
                drawError(canvas, pres.ink)
            }

            Phase.Ready -> {
                drawContent(canvas, pres)
            }
        }
    }

    private fun drawContent(
        canvas: Canvas,
        pres: PagePresentation,
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        contentMatrix(matrix)
        canvas.concat(matrix)
        paint.colorFilter = pres.colorFilter
        val picture = bitmap
        val page = tiles
        if (picture != null) {
            val rect = destination(pres, sourceW.toDouble(), sourceH.toDouble())
            if (pres.rotated) canvas.rotate(QUARTER_TURN, w / 2, h / 2)
            drawRect.set(rect.left.toFloat(), rect.top.toFloat(), rect.right.toFloat(), rect.bottom.toFloat())
            canvas.drawBitmap(picture, source(picture, pres.half), drawRect, paint)
        } else if (page != null) {
            // A page that has not drawn all its tiles yet shows its small copy, or a faint card until that is made, and never the black or
            // white of the reader's background.
            val small = page.placeholder
            if (small != null) {
                drawRect.set(
                    tileDest.left.toFloat(),
                    tileDest.top.toFloat(),
                    tileDest.right.toFloat(),
                    tileDest.bottom.toFloat(),
                )
                canvas.drawBitmap(small, null, drawRect, paint)
            } else {
                drawSkeleton(canvas, presentation.ink, tileDest)
            }
            drawTiles(canvas, page)
        }
        paint.colorFilter = null
        drawPlates(canvas, pres)
        canvas.restore()
        if (translationWorking) drawWorking(canvas, pres.ink)
    }

    // The translated bubbles go over the picture, under the same zoom and crop. A turned page and half of a split page are left alone.
    private fun drawPlates(
        canvas: Canvas,
        pres: PagePresentation,
    ) {
        val result = translation ?: return
        if (translationHidden || pres.rotated || pres.half != PageHalf.Whole || sourceW <= 0 || sourceH <= 0) return
        val rect = destination(pres, sourceW.toDouble(), sourceH.toDouble())
        val key = listOf(result, width, height, rect.left, rect.top, rect.right, rect.bottom)
        if (key != platesKey) {
            platesKey = key
            val image = TextRect(rect.left, rect.top, rect.right, rect.bottom)
            plates = TranslationPlates.layout(result, image, plateText).map { it to plateText.layoutOf(it) }
        }
        for ((plate, layout) in plates) {
            val radius = plate.cornerRadius.toFloat()
            plateRect.set(plate.rect.left.toFloat(), plate.rect.top.toFloat(), plate.rect.right.toFloat(), plate.rect.bottom.toFloat())
            plateFill.color = plate.fill
            canvas.drawRoundRect(plateRect, radius, radius, plateFill)
            canvas.save()
            val box = plate.textBox
            canvas.translate(box.left.toFloat(), (box.top + max(0.0, (box.height - layout.height) / 2)).toFloat())
            layout.draw(canvas)
            canvas.restore()
        }
    }

    // A short light bar that sweeps along the top edge while the page waits for its translation.
    private fun drawWorking(
        canvas: Canvas,
        ink: Int,
    ) {
        val thickness = WORKING_DP * density
        val span = width * WORKING_SHARE
        val travel = width + span
        val phase = ((SystemClock.uptimeMillis() - workingSince) % WORKING_MS) / WORKING_MS.toFloat()
        val left = -span + travel * phase
        paint.color = ink
        paint.alpha = WORKING_ALPHA
        canvas.drawRect(left, 0f, left + span, thickness, paint)
        paint.alpha = 255
        postInvalidateOnAnimation()
    }

    // The tiles of every level that is on hand, coarse first, so a finer one that arrived covers the coarse one under it.
    private fun drawTiles(
        canvas: Canvas,
        page: TilePage,
    ) {
        for (level in tileLevels) {
            for (tile in level) {
                val decoded = page.cached(tile) ?: continue
                val target = TilePlan.dest(tile, tileScale)
                scratch.set(
                    (tileDest.left + target.left).toFloat(),
                    (tileDest.top + target.top).toFloat(),
                    (tileDest.left + target.right).toFloat(),
                    (tileDest.top + target.bottom).toFloat(),
                )
                canvas.drawBitmap(decoded, null, scratch, paint)
            }
        }
    }

    // Zoom first, then the crop about its pivot: the order the Flutter page applied them.
    private fun contentMatrix(out: Matrix) {
        out.reset()
        val z = zoom
        if (!z.isIdentity) {
            out.postScale(z.scale.toFloat(), z.scale.toFloat())
            out.postTranslate(z.translateX.toFloat(), z.translateY.toFloat())
        }
        presentation.crop?.let { crop ->
            val s = crop.scale.toFloat()
            val pivotX = (crop.pivotX * width).toFloat()
            val pivotY = (crop.pivotY * height).toFloat()
            // The crop is applied inside the zoom, so it comes first when mapping a content point to the view.
            cropMatrix.setScale(s, s, pivotX, pivotY)
            out.preConcat(cropMatrix)
        }
    }

    private fun destination(
        pres: PagePresentation,
        imageW: Double,
        imageH: Double,
    ): FrameRect {
        if (pres.rotated) return PageFrames.rotated(imageW, imageH, width.toDouble(), height.toDouble())
        // A half of a wide page is a picture half as wide as the page.
        val shownW = if (pres.half == PageHalf.Whole) imageW else imageW / 2
        val rect = PageFrames.dest(pres.fit, shownW, imageH, width.toDouble(), height.toDouble(), pres.panHeight)
        if (pres.align == 0.5f || rect.width >= width) return rect
        val left = (width - rect.width) * pres.align
        return FrameRect(left, rect.top, left + rect.width, rect.bottom)
    }

    // The part of the bitmap a half shows, in the bitmap's own pixels, or null for all of it.
    private fun source(
        picture: Bitmap,
        half: PageHalf,
    ): android.graphics.Rect? =
        when (half) {
            PageHalf.Whole -> null
            PageHalf.Left -> android.graphics.Rect(0, 0, picture.width / 2, picture.height)
            PageHalf.Right -> android.graphics.Rect(picture.width / 2, 0, picture.width, picture.height)
        }

    // A soft card with a light that sweeps across it, so a page that is still on its way looks like a page being made and not like a hole.
    private fun drawSkeleton(
        canvas: Canvas,
        ink: Int,
        area: FrameRect? = null,
    ) {
        val left = (area?.left ?: 0.0).toFloat()
        val top = (area?.top ?: 0.0).toFloat()
        val right = (area?.right ?: width.toDouble()).toFloat()
        val bottom = (area?.bottom ?: height.toDouble()).toFloat()
        if (right <= left || bottom <= top) return
        skeletonPaint.shader = null
        skeletonPaint.color = withAlpha(ink, SKELETON_ALPHA)
        canvas.drawRect(left, top, right, bottom, skeletonPaint)
        if (area != null) return
        val span = (right - left) * SWEEP_WIDTH
        val phase = (SystemClock.uptimeMillis() % SWEEP_MILLIS).toFloat() / SWEEP_MILLIS
        val x = left - span + (right - left + 2 * span) * phase
        skeletonPaint.shader =
            LinearGradient(
                x,
                0f,
                x + span,
                0f,
                intArrayOf(withAlpha(ink, 0f), withAlpha(ink, SWEEP_ALPHA), withAlpha(ink, 0f)),
                null,
                Shader.TileMode.CLAMP,
            )
        canvas.drawRect(left, top, right, bottom, skeletonPaint)
        skeletonPaint.shader = null
    }

    private fun drawRing(
        canvas: Canvas,
        ink: Int,
    ) {
        val radius = min(width, height) / 2f
        val ring = min(RING_DP * density / 2f, radius)
        val cx = width / 2f
        val cy = min(height / 2f, MAX_RING_Y_DP * density)
        strokePaint.color = withAlpha(ink, RING_ALPHA)
        scratch.set(cx - ring, cy - ring, cx + ring, cy + ring)
        val share = if (loadedBytes >= 0L) PageTransfer.fraction(loadedBytes, totalBytes) else null
        if (share != null) {
            // A determinate ring: a faint track all the way round and the share of it filled from the top.
            strokePaint.color = withAlpha(ink, TRACK_ALPHA)
            canvas.drawArc(scratch, 0f, FULL_TURN, false, strokePaint)
            strokePaint.color = withAlpha(ink, RING_ALPHA)
            canvas.drawArc(scratch, -QUARTER_TURN, FULL_TURN * share, false, strokePaint)
        } else {
            val sweep = ((SystemClock.uptimeMillis() % SPIN_MILLIS).toFloat() / SPIN_MILLIS) * FULL_TURN
            canvas.drawArc(scratch, sweep, ARC_DEGREES, false, strokePaint)
        }
        if (readout.isNotEmpty()) {
            textPaint.color = withAlpha(ink, TEXT_ALPHA)
            textPaint.textSize = READOUT_SP * scaledDensity
            canvas.drawText(readout, cx, cy + ring + READOUT_GAP_DP * density + textPaint.textSize, textPaint)
        }
    }

    private fun drawError(
        canvas: Canvas,
        ink: Int,
    ) {
        val cx = width / 2f
        val cy = min(height / 2f, MAX_RING_Y_DP * density)
        val glyphSize = GLYPH_DP * density
        strokePaint.color = withAlpha(ink, GLYPH_ALPHA)
        drawBrokenPicture(canvas, cx, cy - GLYPH_LIFT_DP * density, glyphSize)
        textPaint.color = withAlpha(ink, TEXT_ALPHA)
        textPaint.textSize = TEXT_SP * scaledDensity
        val maxText = width - 2 * TEXT_MARGIN_DP * density
        val line = TextUtils.ellipsize(errorText, android.text.TextPaint(textPaint), maxText.coerceAtLeast(0f), TextUtils.TruncateAt.END)
        val baseline = cy + glyphSize * LINE_GAP
        canvas.drawText(line, 0, line.length, cx, baseline, textPaint)
        // The Retry button: an outlined pill under the line.
        val pillW = RETRY_W_DP * density
        val pillH = RETRY_H_DP * density
        val top = baseline + RETRY_GAP_DP * density
        retryRect.set(cx - pillW / 2, top, cx + pillW / 2, top + pillH)
        strokePaint.color = withAlpha(ink, PILL_ALPHA)
        canvas.drawRoundRect(retryRect, pillH / 2, pillH / 2, strokePaint)
        textPaint.color = withAlpha(ink, RING_ALPHA)
        canvas.drawText(retryText, cx, retryRect.centerY() + textPaint.textSize / 3, textPaint)
    }

    // A frame with a hill and a sun, broken by a diagonal: small, and no resource to ship.
    private fun drawBrokenPicture(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
    ) {
        val half = size / 2
        glyph.reset()
        glyph.addRoundRect(cx - half, cy - half, cx + half, cy + half, size / 8, size / 8, Path.Direction.CW)
        canvas.drawPath(glyph, strokePaint)
        glyph.reset()
        glyph.moveTo(cx - half, cy + half * HILL)
        glyph.lineTo(cx - half * HILL_FOOT, cy)
        glyph.lineTo(cx - half * HILL_FOOT / 2, cy + half * HILL_DIP)
        glyph.lineTo(cx + half * HILL_FOOT, cy - half * HILL_DIP)
        glyph.lineTo(cx + half, cy + half * HILL)
        canvas.drawPath(glyph, strokePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (phase != Phase.Failed) return super.onTouchEvent(event)
        val onButton = retryRect.contains(event.x, event.y)
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                onButton
            }

            MotionEvent.ACTION_UP -> {
                if (onButton) performClick()
                onButton
            }

            else -> {
                false
            }
        }
    }

    override fun performClick(): Boolean {
        if (phase == Phase.Failed) onRetry?.invoke()
        return super.performClick()
    }

    private companion object {
        const val STROKE_DP = 3f
        const val RING_DP = 34f
        const val MAX_RING_Y_DP = 200f
        const val SPIN_MILLIS = 1000
        const val FULL_TURN = 360f
        const val ARC_DEGREES = 270f
        const val QUARTER_TURN = 90f
        const val RING_ALPHA = 0.7f
        const val TRACK_ALPHA = 0.16f
        const val READOUT_SP = 12f
        const val READOUT_GAP_DP = 10f
        const val GLYPH_ALPHA = 0.38f
        const val TEXT_ALPHA = 0.54f
        const val PILL_ALPHA = 0.24f
        const val GLYPH_DP = 36f
        const val GLYPH_LIFT_DP = 18f
        const val LINE_GAP = 0.9f
        const val TEXT_SP = 12.5f
        const val TEXT_MARGIN_DP = 24f
        const val RETRY_W_DP = 92f
        const val RETRY_H_DP = 32f
        const val RETRY_GAP_DP = 10f
        const val HILL = 0.8f
        const val HILL_FOOT = 0.4f
        const val HILL_DIP = 0.3f
        const val SKELETON_ALPHA = 0.07f
        const val SWEEP_ALPHA = 0.08f
        const val SWEEP_WIDTH = 0.6f
        const val SWEEP_MILLIS = 1400
        const val TILE_MARGIN_DP = 448f
        const val WORKING_DP = 2.5f
        const val WORKING_SHARE = 0.3f
        const val WORKING_MS = 1100L
        const val WORKING_ALPHA = 160
        const val COARSE_LEVELS = 3
    }
}
