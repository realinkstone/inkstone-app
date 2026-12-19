package moe.boundless.kmp.reader.comic

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import moe.boundless.core.model.reader.EndOfChapterAlignment
import moe.boundless.core.model.reader.ZoomTransform
import moe.boundless.kmp.R

/** A row that is one page picture of a long strip. The picture is inset by the column and followed by the gap. */
internal class PageRowView(
    context: Context,
) : FrameLayout(context) {
    /** The picture. */
    val page = PageView(context)

    init {
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Puts the picture [side] pixels in from each edge and leaves [gap] pixels under it. */
    fun place(
        side: Int,
        gap: Int,
    ) {
        val params = page.layoutParams as LayoutParams
        if (params.leftMargin == side && params.rightMargin == side && params.bottomMargin == gap) return
        params.setMargins(side, 0, side, gap)
        page.layoutParams = params
    }
}

/**
 * A cell of a paged layout: one picture, or two pictures side by side meeting at the spine, with half the page spacing on its two
 * sides along the paging axis. The pictures sit on a stage inside a frame that never moves: a single page zooms itself, and a spread
 * zooms as one sheet by moving the stage, which is the [zoomTarget] the zoom layer drives.
 */
internal class PagedCellView(
    context: Context,
) : FrameLayout(context) {
    private val frame = FrameLayout(context)
    private val stage = LinearLayout(context)

    /** The picture of a single cell, or the first page of a spread. */
    val page = PageView(context)

    /** The second page of a spread. It is gone while the cell holds one page. */
    val second = PageView(context)

    private val spreadZoom = SpreadZoom(frame, stage)

    /** Whether the cell holds two pages. */
    var spread: Boolean = false
        private set

    private var reversed = false

    init {
        stage.orientation = LinearLayout.HORIZONTAL
        stage.addView(page, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        stage.addView(second, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        second.visibility = GONE
        frame.addView(stage, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** What the zoom layer moves: the page of a single cell, the stage of a spread. */
    val zoomTarget: ZoomTarget get() = if (spread) spreadZoom else page

    /**
     * Shows one page or two. A right to left spread puts the first page on the right, so the second is first in the row. Nothing is
     * rebuilt when nothing changed.
     */
    fun showSpread(
        on: Boolean,
        reverse: Boolean,
    ) {
        if (spread == on && reversed == reverse) return
        if (!on) spreadZoom.zoom = ZoomTransform.Identity
        spread = on
        reversed = reverse
        second.visibility = if (on) VISIBLE else GONE
        stage.removeView(page)
        stage.removeView(second)
        val first = if (on && reverse) second else page
        val last = if (on && reverse) page else second
        stage.addView(first, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        stage.addView(last, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }

    /** Back to 1x, for a cell that was left. */
    fun resetZoom() {
        if (!page.zoom.isIdentity) page.zoom = ZoomTransform.Identity
        if (!spreadZoom.zoom.isIdentity) spreadZoom.zoom = ZoomTransform.Identity
        page.panLocked = false
        spreadZoom.panLocked = false
    }

    /** Leaves [horizontal] pixels on the left and right and [vertical] above and below. */
    fun place(
        horizontal: Int,
        vertical: Int,
    ) {
        val params = frame.layoutParams as LayoutParams
        if (params.leftMargin == horizontal && params.topMargin == vertical) return
        params.setMargins(horizontal, vertical, horizontal, vertical)
        frame.layoutParams = params
    }
}

/**
 * The break between two stitched chapters of Infinite Scroll: "END OF X" over a short bar, and the name of the chapter that follows.
 * The strip runs on into that chapter by itself, so the break has no buttons. It is a row of the one strip, so nothing is replaced and
 * nothing above it moves. The words are in the app's face, and the card rises in once as it first comes into view.
 */
internal class DividerRowView(
    context: Context,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val eyebrow = TextView(context)
    private val bar = View(context)
    private val title = TextView(context)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        contentDescription = null
        setPadding(0, dp(PAD_DP), 0, dp(PAD_DP))
        eyebrow.setTextSize(TypedValue.COMPLEX_UNIT_SP, EYEBROW_SP)
        eyebrow.letterSpacing = EYEBROW_SPACING
        eyebrow.gravity = Gravity.CENTER
        eyebrow.typeface = face(context, R.font.bricolage_grotesque_semibold)
        addView(eyebrow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(
            bar,
            LayoutParams(dp(BAR_WIDTH_DP), dp(BAR_HEIGHT_DP)).apply {
                topMargin = dp(BAR_GAP_DP)
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        title.typeface = face(context, R.font.bricolage_grotesque_bold)
        title.gravity = Gravity.CENTER
        title.maxLines = TITLE_LINES
        title.ellipsize = TextUtils.TruncateAt.END
        addView(
            title,
            LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(TITLE_GAP_DP)
                gravity = Gravity.CENTER_HORIZONTAL
            },
        )
    }

    /** Sets the sentence and the ink, with [inset] pixels kept clear on each side and the [gap] of the strip left under the row. */
    fun bind(
        row: StripRow.Divider,
        sentence: String,
        ink: Int,
        inset: Int,
        gap: Int,
        animate: Boolean,
    ) {
        eyebrow.text = context.getString(R.string.reader_comic_card_ended, row.ended).uppercase()
        eyebrow.setTextColor(withAlpha(ink, TEXT_ALPHA))
        bar.background =
            GradientDrawable().apply {
                cornerRadius = dp(BAR_HEIGHT_DP) / 2f
                setColor(withAlpha(ink, BAR_ALPHA))
            }
        title.text = row.next
        title.setTextColor(withAlpha(ink, TITLE_ALPHA))
        title.contentDescription = sentence
        eyebrow.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(inset, dp(PAD_DP), inset, dp(PAD_DP) + gap)
        val same = row.key == boundKey
        boundKey = row.key
        if (animate && ValueAnimator.areAnimatorsEnabled()) {
            hide()
            waiting = true
            watch()
        } else if (!same) {
            waiting = false
            settle()
        }
    }

    // The card is drawn at rest until its entrance is due.
    private val rising get() = listOf(eyebrow, bar, title)
    private var waiting = false
    private var boundKey: String? = null
    private var watching = false
    private val scrolled = ViewTreeObserver.OnScrollChangedListener { check() }

    private fun hide() {
        for (view in rising) {
            view.animate().cancel()
            view.alpha = 0f
            view.translationY = dp(RISE_DP).toFloat()
        }
        bar.scaleX = BAR_FROM
    }

    private fun settle() {
        for (view in rising) {
            view.animate().cancel()
            view.alpha = 1f
            view.translationY = 0f
        }
        bar.scaleX = 1f
        unwatch()
    }

    private fun watch() {
        if (watching || !isAttachedToWindow) return
        watching = true
        viewTreeObserver.addOnScrollChangedListener(scrolled)
        post { check() }
    }

    private fun unwatch() {
        if (!watching) return
        watching = false
        if (viewTreeObserver.isAlive) viewTreeObserver.removeOnScrollChangedListener(scrolled)
    }

    // The entrance plays when a third of the card is on the screen, once; scrolling back to it finds it at rest.
    private fun check() {
        if (!waiting) return unwatch()
        val seen = Rect()
        if (!getGlobalVisibleRect(seen) || seen.height() < height * VISIBLE_SHARE) return
        waiting = false
        unwatch()
        rising.forEachIndexed { index, view ->
            view
                .animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * STAGGER_MS)
                .setDuration(ENTRANCE_MS)
                .setInterpolator(DecelerateInterpolator(2f))
                .start()
        }
        bar
            .animate()
            .scaleX(1f)
            .setStartDelay(STAGGER_MS)
            .setDuration(ENTRANCE_MS)
            .setInterpolator(DecelerateInterpolator(2f))
            .start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (waiting) watch()
    }

    override fun onDetachedFromWindow() {
        unwatch()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val PAD_DP = 48
        const val EYEBROW_SP = 11f
        const val EYEBROW_SPACING = 0.14f
        const val BAR_WIDTH_DP = 40
        const val BAR_HEIGHT_DP = 3
        const val BAR_GAP_DP = 12
        const val BAR_ALPHA = 0.85f
        const val BAR_FROM = 0.05f
        const val TITLE_SP = 22f
        const val TITLE_LINES = 3
        const val TITLE_GAP_DP = 14
        const val TITLE_ALPHA = 0.95f
        const val TEXT_ALPHA = 0.54f
        const val RISE_DP = 18
        const val STAGGER_MS = 70L
        const val ENTRANCE_MS = 550L
        const val VISIBLE_SHARE = 0.33f
    }
}

/** The bundled face [font] of the app, or the system face when it cannot load. */
private fun face(
    context: Context,
    font: Int,
): Typeface = runCatching { ResourcesCompat.getFont(context, font) }.getOrNull() ?: Typeface.DEFAULT

/**
 * The end of the last loaded chapter: "End of X", then the Next card, or "End of series", and under Pull the line that says to pull.
 * The Add a Comment button and the top comments of the Flutter block belong to the comments slice and are not drawn here.
 */
internal class EndRowView(
    context: Context,
) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val title = TextView(context)
    private val prompt = TextView(context)
    private val next = TextView(context)
    private val seriesEnd = TextView(context)

    init {
        orientation = VERTICAL
        val vertical = dp(PAD_DP)
        setPadding(0, vertical, 0, vertical)
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
        title.setTypeface(title.typeface, android.graphics.Typeface.BOLD)
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_SP, PROMPT_SP)
        seriesEnd.setTextSize(TypedValue.COMPLEX_UNIT_SP, PROMPT_SP)
        next.setTextSize(TypedValue.COMPLEX_UNIT_SP, NEXT_SP)
        next.maxLines = 1
        next.ellipsize = TextUtils.TruncateAt.END
        next.gravity = Gravity.CENTER
        next.isClickable = true
        next.isFocusable = true
        next.setPadding(dp(NEXT_H_DP), dp(NEXT_V_DP), dp(NEXT_H_DP), dp(NEXT_V_DP))
        addView(title, wrap())
        addView(prompt, wrap().apply { topMargin = dp(GAP_DP) })
        addView(next, wrap().apply { topMargin = dp(GAP_DP) })
        addView(seriesEnd, wrap().apply { topMargin = dp(SERIES_GAP_DP) })
    }

    /** The card was pressed. */
    var onNext: (() -> Unit)? = null

    init {
        next.setOnClickListener { onNext?.invoke() }
    }

    /** Draws the block for [row]. The words come from [resources], so a language change applies when the row binds again. */
    fun bind(
        row: StripRow.End,
        ink: Int,
        pullPrompt: Boolean,
        alignment: EndOfChapterAlignment,
        inset: Int,
        gap: Int,
    ) {
        val gravity =
            when (alignment) {
                EndOfChapterAlignment.Left -> Gravity.START
                EndOfChapterAlignment.Center -> Gravity.CENTER_HORIZONTAL
                EndOfChapterAlignment.Right -> Gravity.END
            }
        for (child in arrayOf(title, prompt, next, seriesEnd)) (child.layoutParams as LayoutParams).gravity = gravity
        setPadding(inset, dp(PAD_DP), inset, dp(PAD_DP) + gap)
        title.text = context.getString(R.string.reader_comic_end_of, row.label)
        title.setTextColor(withAlpha(ink, TITLE_ALPHA))
        val hasNext = !row.endsSeries
        val label = row.nextLabel ?: context.getString(R.string.reader_comic_next_chapter_fallback)
        prompt.visibility = if (hasNext && pullPrompt) View.VISIBLE else View.GONE
        prompt.text = "↑ " + context.getString(R.string.reader_comic_pull_up, label)
        prompt.setTextColor(withAlpha(ink, PROMPT_ALPHA))
        next.visibility = if (hasNext) View.VISIBLE else View.GONE
        next.text = context.getString(R.string.reader_comic_next, label)
        next.setTextColor(withAlpha(ink, NEXT_ALPHA))
        val outline =
            GradientDrawable().apply {
                cornerRadius = dp(NEXT_CORNER_DP).toFloat()
                setStroke(density.toInt().coerceAtLeast(1), withAlpha(ink, OUTLINE_ALPHA))
            }
        next.background = RippleDrawable(ColorStateList.valueOf(withAlpha(ink, RIPPLE_ALPHA)), outline, null)
        seriesEnd.visibility = if (hasNext) View.GONE else View.VISIBLE
        seriesEnd.text = context.getString(R.string.reader_comic_end_of_series)
        seriesEnd.setTextColor(withAlpha(ink, SERIES_ALPHA))
    }

    private fun wrap(): LayoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Int): Int = (value * density).toInt()

    private companion object {
        const val PAD_DP = 28
        const val GAP_DP = 12
        const val SERIES_GAP_DP = 12
        const val TITLE_SP = 14f
        const val PROMPT_SP = 13f
        const val NEXT_SP = 14f
        const val NEXT_H_DP = 20
        const val NEXT_V_DP = 12
        const val NEXT_CORNER_DP = 20
        const val TITLE_ALPHA = 0.7f
        const val PROMPT_ALPHA = 0.54f
        const val NEXT_ALPHA = 0.7f
        const val OUTLINE_ALPHA = 0.24f
        const val RIPPLE_ALPHA = 0.2f
        const val SERIES_ALPHA = 0.38f
    }
}

internal fun withAlpha(
    color: Int,
    alpha: Float,
): Int = Color.argb((Color.alpha(color) * alpha).toInt(), Color.red(color), Color.green(color), Color.blue(color))
