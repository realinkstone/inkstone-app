package moe.boundless.desktop.ui.nav

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import moe.boundless.desktop.ui.shell.Motion

/** How a page change moves. */
internal enum class PageKind {
    /** Nothing moves. */
    Rest,

    /** A page slides in from the right over the page or the tabs, which drift a quarter of the way and dim. */
    Push,

    /** The page slides out to the right and the one under it comes back. */
    Pop,

    /** The reader rushes in from slightly too close while what is under it recedes. */
    WhooshIn,

    /** The reader rushes past the camera and fades while what is under it returns from far away. */
    WhooshOut,

    /** A plain fade: Reduce Motion, and one page replacing another at the same depth. */
    Fade,
}

/** What a page does in a change: arrive over the rest, sit under the arriving one, leave off the top, or come back from under. */
internal enum class PageRole { Arriving, Covered, Leaving, Uncovered }

/** Where a page is: [dx] in widths of the window (0 in place, 1 off to the right), its [scale] and its [alpha]. */
internal data class PagePose(
    val dx: Float = 0f,
    val scale: Float = 1f,
    val alpha: Float = 1f,
) {
    companion object {
        val Rest = PagePose()
        val Hidden = PagePose(alpha = 0f)
    }
}

/** The poses of a page change at progress `p` from 0 to 1, as pure numbers so a test reads them. */
internal object PagePoses {
    /** The share of the width the page under a slide drifts. */
    const val PARALLAX = 0.25f

    private const val FADE_SHARE = 0.4f
    private const val WHOOSH_CLOSE = 1.14f
    private const val WHOOSH_FAR = 0.9f
    private const val UNDER_DIM = 0.3f

    private fun ramp(
        p: Float,
        share: Float,
    ): Float = (p / share).coerceIn(0f, 1f)

    /** The pose of a page in [role] when [kind] is [p] of the way. */
    fun pose(
        kind: PageKind,
        role: PageRole,
        p: Float,
    ): PagePose =
        when (kind) {
            PageKind.Rest -> {
                PagePose.Rest
            }

            PageKind.Push -> {
                when (role) {
                    PageRole.Arriving -> PagePose(dx = 1f - p, alpha = ramp(p, FADE_SHARE))
                    PageRole.Covered -> PagePose(dx = -p * PARALLAX, alpha = 1f - UNDER_DIM * p)
                    else -> PagePose.Rest
                }
            }

            PageKind.Pop -> {
                when (role) {
                    PageRole.Leaving -> PagePose(dx = p, alpha = 1f - UNDER_DIM * p)
                    PageRole.Uncovered -> PagePose(dx = -(1f - p) * PARALLAX, alpha = 1f - UNDER_DIM * (1f - p))
                    else -> PagePose.Rest
                }
            }

            PageKind.WhooshIn -> {
                when (role) {
                    PageRole.Arriving -> PagePose(scale = WHOOSH_CLOSE - (WHOOSH_CLOSE - 1f) * p, alpha = ramp(p, 0.6f))
                    PageRole.Covered -> PagePose(scale = 1f - (1f - WHOOSH_FAR) * p, alpha = 1f - p)
                    else -> PagePose.Rest
                }
            }

            PageKind.WhooshOut -> {
                when (role) {
                    PageRole.Leaving -> PagePose(scale = 1f + (WHOOSH_CLOSE - 1f) * p, alpha = 1f - ramp(p, 0.6f))
                    PageRole.Uncovered -> PagePose(scale = WHOOSH_FAR + (1f - WHOOSH_FAR) * p, alpha = ramp(p, 0.6f))
                    else -> PagePose.Rest
                }
            }

            PageKind.Fade -> {
                when (role) {
                    PageRole.Arriving -> PagePose(alpha = p)
                    PageRole.Leaving -> PagePose(alpha = 1f - p)
                    else -> PagePose.Rest
                }
            }
        }

    /** The kind of change from a stack of [fromDepth] pages to one of [toDepth], when [reader] is the page that came or went. */
    fun kindOf(
        fromDepth: Int,
        toDepth: Int,
        reader: Boolean,
        reduceMotion: Boolean,
    ): PageKind =
        when {
            reduceMotion || fromDepth == toDepth -> PageKind.Fade
            toDepth > fromDepth -> if (reader) PageKind.WhooshIn else PageKind.Push
            else -> if (reader) PageKind.WhooshOut else PageKind.Pop
        }

    /** How long [kind] takes in milliseconds. */
    fun millis(kind: PageKind): Int =
        when (kind) {
            PageKind.WhooshIn, PageKind.WhooshOut -> Motion.WHOOSH_MS
            PageKind.Fade -> Motion.FADE_MS
            else -> Motion.PAGE_MS
        }

    /** The curve of [kind]. */
    fun easing(kind: PageKind): Easing =
        when (kind) {
            PageKind.WhooshIn, PageKind.WhooshOut -> Motion.Whoosh
            else -> Motion.Standard
        }
}

/**
 * The state of the page change in progress, shared by the host that draws the pushed pages and the shell that draws the tabs under
 * them. [plan] reads the new stack while composing, so the first frame of a change already shows its first pose, and [run] plays it.
 * Progress is read only while drawing, so a slide redraws layers and recomposes nothing.
 */
@Stable
internal class PageHost {
    private val progress = mutableFloatStateOf(1f)
    private val restDepth = mutableIntStateOf(0)

    /** The kind of the change in progress, [PageKind.Rest] when none. */
    var kind by mutableStateOf(PageKind.Rest)
        private set

    /** The page that is leaving, or the one a new page slides over, while a change plays. Null when the tabs are the one. */
    var leaving by mutableStateOf<Route?>(null)
        private set

    private var tabsInvolved = false
    private var readerInFront by mutableStateOf(false)
    private var seen = false
    private var lastTop: Route? = null
    private var lastDepth = 0

    /** The progress of the change in progress, 0 to 1. Read while drawing. */
    val progressNow: Float get() = progress.floatValue

    /** Takes the stack as it is now, and starts a change when it differs from the last one. Called while composing. */
    fun plan(
        top: Route?,
        depth: Int,
        reduceMotion: Boolean,
    ) {
        if (!seen) {
            seen = true
            lastTop = top
            lastDepth = depth
            restDepth.intValue = depth
            readerInFront = top is Route.Reader
            return
        }
        if (top == lastTop && depth == lastDepth) return
        val before = lastTop
        val beforeDepth = lastDepth
        lastTop = top
        lastDepth = depth
        val reader = top is Route.Reader || before is Route.Reader
        kind = PagePoses.kindOf(beforeDepth, depth, reader, reduceMotion)
        leaving = before
        tabsInvolved = beforeDepth == 0 || depth == 0
        progress.floatValue = 0f
        restDepth.intValue = depth
        readerInFront = top is Route.Reader
    }

    /** Plays the change [plan] started, then lets the pages that were leaving go. */
    suspend fun run() {
        val playing = kind
        if (playing == PageKind.Rest) return
        animate(0f, 1f, animationSpec = tween(PagePoses.millis(playing), easing = PagePoses.easing(playing))) { value, _ ->
            progress.floatValue = value
        }
        progress.floatValue = 1f
        kind = PageKind.Rest
        leaving = null
    }

    /** The pose of the page in [role] now. Read while drawing. */
    fun pose(role: PageRole): PagePose = PagePoses.pose(kind, role, progress.floatValue)

    /**
     * The pose of the page of the tab in front now: in front with no page pushed, hidden under the pages with one, and moving with
     * a slide that covers it or uncovers it. The reader's rush moves the whole window instead, see [windowPose].
     */
    fun tabsPose(): PagePose {
        val playing = kind
        val covered = restDepth.intValue > 0
        if (playing == PageKind.Rest || !tabsInvolved) return if (covered) PagePose.Hidden else PagePose.Rest
        val p = progress.floatValue
        return when (playing) {
            PageKind.Push, PageKind.Pop -> PagePoses.pose(playing, if (covered) PageRole.Covered else PageRole.Uncovered, p)
            else -> PagePose.Rest
        }
    }

    /**
     * The pose of the sidebar with the page beside it: it recedes as the reader rushes in and returns as the reader leaves, and
     * stays out of sight while the reader fills the window. Every other change leaves it where it is, so a pushed page slides in
     * beside the sidebar and not over it.
     */
    fun windowPose(): PagePose {
        val playing = kind
        return when (playing) {
            PageKind.WhooshIn -> PagePoses.pose(playing, PageRole.Covered, progress.floatValue)
            PageKind.WhooshOut -> PagePoses.pose(playing, PageRole.Uncovered, progress.floatValue)
            PageKind.Rest -> if (readerInFront) PagePose.Hidden else PagePose.Rest
            else -> PagePose.Rest
        }
    }
}

/** The page change the window plays, provided by the window. A test that draws pages alone gets a quiet one. */
internal val LocalPageHost = staticCompositionLocalOf { PageHost() }
