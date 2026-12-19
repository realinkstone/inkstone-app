package moe.boundless.kmp.reader.curl

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import moe.boundless.core.model.reader.curl.CurlDirection
import moe.boundless.core.model.reader.curl.CurlEdgePull
import moe.boundless.core.model.reader.curl.CurlGesture
import moe.boundless.core.model.reader.curl.CurlMove
import moe.boundless.core.model.reader.curl.CurlRelease
import moe.boundless.core.model.reader.curl.CurlSpring
import moe.boundless.core.model.reader.curl.Easing
import moe.boundless.core.model.reader.curl.Rect
import moe.boundless.core.model.reader.curl.SheetCurl
import moe.boundless.core.model.reader.curl.SpineCurl
import moe.boundless.core.model.reader.curl.SpineGeometry
import moe.boundless.core.model.reader.curl.SpineSpring
import kotlin.math.abs
import kotlin.math.max

/** What a paged reader gives its page curl: the pager's cells to take pictures of and move, and where a turn ends. */
internal interface CurlHost {
    /** The reader's root: the overlay goes into it, covering the pager. */
    val curlRoot: FrameLayout

    /** A horizontal pager, the setting on, motion allowed. */
    val curlWanted: Boolean

    /** Reading right to left: pages lift from the left edge. */
    val curlRtl: Boolean

    val curlCount: Int

    /** The page background and the paper behind a lifted page, as RGB between 0 and 1. */
    val curlBackground: Int
    val curlPaper: FloatArray

    fun curlCurrent(): Int

    /** Shows cell [index] at once, with no animation and no report. */
    fun curlGo(index: Int)

    /** A page zoomed in is panned and not turned. */
    fun curlIsZoomed(): Boolean

    /** The view of cell [index] if it is laid out, so a picture of it is the page. */
    fun curlCell(index: Int): View?

    /** Whether cell [index] holds two pages meeting at a spine. A turn between two such cells lifts one leaf at the spine. */
    fun curlSpread(index: Int): Boolean

    /**
     * Where the page that turns is drawn in cell [index], in the cell's pixels: the page of a single cell, the leaf of a spread. Only
     * the page rolls and never the backdrop around it. Null when it fills what it is on.
     */
    fun curlPage(index: Int): RectF? = null

    /** Whether cell [index] is drawn with its content. */
    fun curlIsReady(index: Int): Boolean

    /** The turn has been put away: the reader hears of it as it hears of any settled scroll. */
    fun curlSettled()

    /**
     * The finger is dragging past the first or last page, or has stopped ([pull] null). Its distance is in dp. The reader shows the
     * hint that grows with it.
     */
    fun curlEdgeDrag(pull: CurlEdgePull?)

    /** The finger lifted after dragging [distanceDp] past the first or last page: forward past the end when [forward]. */
    fun curlEdge(
        forward: Boolean,
        distanceDp: Double,
    )
}

/** The curl, or null where there is none to have: before Android 13, or when the device's shader compiler refuses it. The reader then turns plain. */
internal fun pageCurlOrNull(
    host: CurlHost,
    touchSlop: Float,
): PageCurl? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return try {
        PageCurl(host, touchSlop)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * The page curl of a paged reader: the finger, the overlay, and the run that finishes a turn. The reader owns the pages. While a
 * turn is on screen the pager is moved to the page the turn reveals, under the overlay, and put where the turn ends before the overlay
 * goes, so nothing shows between the last frame and the page itself. Needs the AGSL shader of Android 13; older devices turn plain.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class PageCurl(
    private val host: CurlHost,
    touchSlop: Float,
) : CurlTouch {
    private val view = CurlView(host.curlRoot.context)
    private val snapshot = ViewSnapshot()
    private val snapshotUpper = ViewSnapshot()
    private val slop = touchSlop
    private var gesture = CurlGesture(rtl = false)
    private var direction: CurlDirection? = null
    private var tilt = 0.0
    private var progress = 0.0
    private var fromIndex = 0
    private var capturing = false
    private var lastX = 0f
    private var tracker: VelocityTracker? = null
    private var taking = false
    private var edgeShown = false
    private var run: Run? = null
    private var queued: Run? = null
    private var sheet: Bitmap? = null

    // A spread turn has the second picture, of the spread the leaf turns to.
    private var upper: Bitmap? = null
    private var spread = false
    private var pageBox: RectF? = null

    /** True from the moment a turn begins until it has been put away: the reader holds its position reports. */
    var holdsReports = false
        private set

    private var closing = false
    private var queuedTurn: Boolean? = null

    val isActive: Boolean get() = direction != null || closing

    private class Run(
        val from: Double,
        val to: Double,
        val velocity: Double,
        val completed: Boolean,
        val timed: Boolean,
        var startedAt: Long = 0L,
    )

    /** Puts the overlay into the reader's root at [index], above the pager and below the dimmer, so a turning page is dimmed as the page is. */
    fun install(index: Int) {
        host.curlRoot.addView(view, index, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Stops a turn on screen where it began. Call when the window changes size or the reader goes away. */
    fun cancel() {
        queuedTurn = null
        clearEdge()
        if (isActive) finish(completed = false)
    }

    fun release() {
        cancel()
        snapshot.release()
        snapshotUpper.release()
        host.curlRoot.removeView(view)
    }

    // ---- the finger

    /**
     * Offered the move that would start a drag the list or the zoom layer might take. True when the curl takes it: a mostly
     * horizontal drag beyond the slop, on a page that is not zoomed in. [downX] and [downY] are where the finger came down.
     */
    override fun intercept(
        ev: MotionEvent,
        downX: Float,
        downY: Float,
    ): Boolean {
        if (!host.curlWanted || isActive || run != null || host.curlIsZoomed()) return false
        val dx = ev.x - downX
        val dy = ev.y - downY
        if (abs(dx) < slop || abs(dx) <= abs(dy)) return false
        gesture = CurlGesture(rtl = host.curlRtl, edgeOnRelease = true)
        gesture.begin(downY.toDouble())
        tracker?.recycle()
        tracker = VelocityTracker.obtain().also { it.addMovement(ev) }
        taking = true
        lastX = downX
        step(ev.x)
        return true
    }

    /** Whether the curl has the drag the zoom layer gave it. */
    override val isTaking: Boolean get() = taking

    override fun touch(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(ev)
                step(ev.x)
            }

            MotionEvent.ACTION_UP -> {
                tracker?.addMovement(ev)
                tracker?.computeCurrentVelocity(VELOCITY_UNITS)
                val velocity = tracker?.xVelocity?.toDouble() ?: 0.0
                finishDrag(velocity)
            }

            MotionEvent.ACTION_CANCEL -> {
                finishDrag(0.0)
            }
        }
    }

    private fun finishDrag(velocity: Double) {
        taking = false
        tracker?.recycle()
        tracker = null
        clearEdge()
        when (val release = gesture.end(velocity, travelWidth())) {
            is CurlRelease.Settle -> {
                val next = Run(release.from, release.target, release.velocity, release.completed, timed = false)
                if (capturing) queued = next else begin(next)
            }

            is CurlRelease.FlatTurn -> {
                flat(release.direction.isForward)
            }

            is CurlRelease.Edge -> {
                // A flick is as good as a firm pull; the reader judges the rest against the threshold the hint showed.
                val dp = release.distance / density
                host.curlEdge(release.forward, if (release.flick) max(dp, CurlGesture.EDGE_FLICK_DISTANCE) else dp)
            }

            CurlRelease.None -> {}
        }
    }

    private fun step(x: Float) {
        val dx = (x - lastX).toDouble()
        lastX = x
        val height = host.curlRoot.height.toDouble()
        when (val move = gesture.move(dx, travelWidth(), height) { turn -> canTurn(turn) }) {
            is CurlMove.Begin -> {
                if (start(move.direction, move.tilt)) {
                    (gesture.beganOk() as? CurlMove.Progress)?.let { set(it.progress) }
                } else {
                    gesture.beginFailed()
                }
            }

            is CurlMove.Progress -> {
                set(move.progress)
            }

            is CurlMove.Edge -> {
                host.curlEdge(move.forward, CurlGesture.EDGE_PULL / density)
            }

            CurlMove.None -> {}
        }
        showEdge()
    }

    private val density: Double get() =
        host.curlRoot.resources.displayMetrics.density
            .toDouble()

    // The drag past an end, as the hint draws it.
    private fun showEdge() {
        val drag = gesture.edgeDrag()
        if (drag == null) {
            clearEdge()
            return
        }
        edgeShown = true
        host.curlEdgeDrag(CurlEdgePull(drag.forward, drag.distance / density))
    }

    private fun clearEdge() {
        if (!edgeShown) return
        edgeShown = false
        host.curlEdgeDrag(null)
    }

    // How far the finger travels for a whole turn: the width of the screen, or of the leaf when a spread turns, so the fold stays under
    // the finger from the outer edge to the spine.
    private fun travelWidth(): Double {
        val full =
            host.curlRoot.width
                .toDouble()
                .coerceAtLeast(1.0)
        val leaf =
            if (spread && direction != null) {
                pageBox?.width()?.toDouble() ?: (full / 2)
            } else {
                val cell = host.curlCurrent()
                if (host.curlSpread(cell) && (host.curlSpread(cell + 1) || host.curlSpread(cell - 1))) {
                    host.curlPage(cell)?.width()?.toDouble() ?: (full / 2)
                } else {
                    full
                }
            }
        return leaf.coerceAtLeast(1.0)
    }

    private fun canTurn(turn: CurlDirection): Boolean {
        val target = host.curlCurrent() + if (turn.isForward) 1 else -1
        return target in 0 until host.curlCount
    }

    // ---- a turn

    /**
     * Takes a picture of the sheet (the page showing going forward, the one before it going back) and, when it arrives, puts the
     * overlay up over the pager, which is moved to the page the turn reveals. True when the picture is on its way, false with
     * everything as it was when there is nothing to bend.
     */
    private fun start(
        turn: CurlDirection,
        tilt: Double,
    ): Boolean {
        if (!host.curlWanted || isActive || host.curlRoot.width <= 0 || host.curlIsZoomed()) return false
        val cell = host.curlCurrent()
        val target = cell + if (turn.isForward) 1 else -1
        if (target !in 0 until host.curlCount) return false
        val sheetIndex = if (turn.isForward) cell else target
        val sheetView = host.curlCell(sheetIndex) ?: return false
        // A page that has not loaded would curl as a blank sheet, so the turn is a plain one instead.
        if (!host.curlIsReady(sheetIndex)) return false
        // Between two spreads one leaf lifts at the spine and its back shows the page after it, so both spreads are pictured.
        val spineTurn = host.curlSpread(sheetIndex) && host.curlSpread(sheetIndex + 1)
        val upperView = if (spineTurn) host.curlCell(sheetIndex + 1) else null
        if (spineTurn && (upperView == null || !host.curlIsReady(sheetIndex + 1))) return false
        holdsReports = true
        direction = turn
        this.tilt = tilt
        fromIndex = cell
        spread = spineTurn
        pageBox = host.curlPage(sheetIndex)
        progress = if (turn.isForward) 0.0 else 1.0
        capturing = true
        snapshot.capture(sheetView, host.curlBackground) { bitmap ->
            if (upperView == null) {
                captured(bitmap, null, turn)
            } else if (direction != turn || !capturing || bitmap == null) {
                bitmap?.recycle()
                captured(null, null, turn)
            } else {
                snapshotUpper.capture(upperView, host.curlBackground) { second -> captured(bitmap, second, turn) }
            }
        }
        return true
    }

    private fun captured(
        bitmap: Bitmap?,
        second: Bitmap?,
        turn: CurlDirection,
    ) {
        if (direction != turn || !capturing) {
            bitmap?.recycle()
            second?.recycle()
            return
        }
        capturing = false
        if (bitmap == null || (spread && second == null)) {
            bitmap?.recycle()
            second?.recycle()
            abandon()
            return
        }
        sheet = bitmap
        upper = second
        if (second != null) view.setSpread(bitmap, second) else view.setSheet(bitmap)
        host.curlGo(if (turn.isForward) fromIndex + 1 else fromIndex)
        view.visibility = View.VISIBLE
        draw()
        queued?.let {
            queued = null
            begin(it)
        }
    }

    /** The picture could not be taken: the turn is a plain one, by the same rule as a curled one. */
    private fun abandon() {
        val queuedRun = queued
        queued = null
        val turn = direction
        direction = null
        holdsReports = false
        if (taking) {
            gesture.abandon()
        } else if (queuedRun != null && queuedRun.completed && turn != null) {
            flat(turn.isForward)
        }
        host.curlSettled()
        queuedTurn?.let {
            queuedTurn = null
            flat(it)
        }
    }

    private fun flat(forward: Boolean) {
        val target = host.curlCurrent() + if (forward) 1 else -1
        if (target !in 0 until host.curlCount) return
        host.curlGo(target)
        host.curlSettled()
    }

    private fun set(value: Double) {
        progress = value
        draw()
    }

    private fun draw() {
        if (sheet == null || view.visibility != View.VISIBLE) return
        if (spread) {
            // The spine rules are in dp, as the Flutter ones are in logical pixels, and the shader works in pixels.
            val density = view.resources.displayMetrics.density
            val page =
                pageBox?.let {
                    Rect(
                        it.left / density.toDouble(),
                        it.top / density.toDouble(),
                        it.right / density.toDouble(),
                        it.bottom / density.toDouble(),
                    )
                }
            val geometry =
                SpineGeometry(
                    view.width / density.toDouble(),
                    view.height / density.toDouble(),
                    density.toDouble(),
                    leafOnRight = !host.curlRtl,
                    page = page,
                )
            view.showSpine(SpineCurl.poseAt(progress, geometry, tilt * SPINE_TILT), geometry, density, BLEED)
            return
        }
        val box = pageBox
        val pose =
            if (box == null) {
                SheetCurl.poseAt(progress, view.width.toDouble(), view.height.toDouble(), host.curlRtl, tilt)
            } else {
                SheetCurl.poseAt(
                    progress,
                    Rect(box.left.toDouble(), box.top.toDouble(), box.right.toDouble(), box.bottom.toDouble()),
                    host.curlRtl,
                    tilt,
                )
            }
        view.show(pose, host.curlPaper, BLEED, box)
    }

    // ---- finishing

    /** A turn started by a tap, a key or the scrubber: the page curls over in a timed run. False when it cannot curl. */
    fun turn(forward: Boolean): Boolean {
        if (!host.curlWanted) return false
        if (isActive) {
            // A tap during a turn lands it at once and the next turn follows, so quick taps are not lost; a finger on the page keeps it.
            if (taking) return true
            run?.let { finish(it.completed) }
            queuedTurn = forward
            return true
        }
        val direction = if (forward) CurlDirection.Forward else CurlDirection.Back
        if (!start(direction, CurlGesture.AUTO_TILT)) return false
        val next = Run(progress, if (forward) 1.0 else 0.0, 0.0, completed = true, timed = true)
        if (capturing) queued = next else begin(next)
        return true
    }

    private fun begin(next: Run) {
        next.startedAt = SystemClock.uptimeMillis()
        run = next
        view.postOnAnimation(::tick)
    }

    private fun tick() {
        val current = run ?: return
        val elapsed = SystemClock.uptimeMillis() - current.startedAt
        if (current.timed) {
            val millis = if (spread) CurlGesture.AUTO_SPINE_MILLIS else CurlGesture.AUTO_SHEET_MILLIS
            val share = (elapsed.toDouble() / millis).coerceIn(0.0, 1.0)
            set(current.from + (current.to - current.from) * Easing.EaseInOutCubic.transform(share))
            if (share >= 1.0) finish(current.completed) else view.postOnAnimation(::tick)
        } else {
            val seconds = elapsed / MILLIS
            // A leaf of a spread settles slower than a sheet: a page of a book is heavier than a card.
            val state =
                if (spread) {
                    SpineSpring.at(current.from, current.to, current.velocity, seconds)
                } else {
                    CurlSpring.at(current.from, current.to, current.velocity, seconds)
                }
            set(state.position.coerceIn(0.0, 1.0))
            val rest =
                if (spread) {
                    SpineSpring.duration(current.from, current.to, current.velocity)
                } else {
                    CurlSpring.duration(current.from, current.to, current.velocity)
                }
            if (seconds >= rest) {
                finish(current.completed)
            } else {
                view.postOnAnimation(::tick)
            }
        }
    }

    /** Puts the turn away. The pager is moved to where the turn ended while the overlay still covers it. */
    private fun finish(completed: Boolean) {
        val turn = direction ?: return
        run = null
        queued = null
        capturing = false
        val landing = if (completed) fromIndex + if (turn.isForward) 1 else -1 else fromIndex
        if (host.curlCurrent() != landing) host.curlGo(landing)
        direction = null
        closing = true
        // The pager lays out on the next frame; the overlay goes the frame after, so nothing shows between.
        view.postOnAnimation {
            view.postOnAnimation {
                closing = false
                view.visibility = View.GONE
                sheet?.recycle()
                sheet = null
                upper?.recycle()
                upper = null
                spread = false
                pageBox = null
                holdsReports = false
                host.curlSettled()
                queuedTurn?.let {
                    queuedTurn = null
                    if (!turn(it)) flat(it)
                }
            }
        }
    }

    private companion object {
        const val BLEED = 0.14f

        // Keeps the fold of a spread turn near parallel to the spine.
        const val SPINE_TILT = 0.4
        const val VELOCITY_UNITS = 1000
        const val MILLIS = 1000.0
    }
}
