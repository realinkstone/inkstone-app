package moe.boundless.kmp.reader.novel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Paint.FontMetricsInt
import android.graphics.Path
import android.text.Layout
import android.text.Selection
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.LineHeightSpan
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import androidx.appcompat.widget.AppCompatTextView
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.core.model.reader.novel.ProseDecoration
import moe.boundless.core.model.reader.novel.ProseDecorations
import moe.boundless.kmp.R
import kotlin.math.max
import kotlin.math.min

/** What the selection menu of a text view asks the renderer for. */
internal enum class SelectionAction {
    Highlight,
    Note,
    Copy,
    ShareCard,
}

/** The renderer's side of a page or paragraph view: what it hears about the selection and the menu. */
internal interface ProsePageHost {
    /** The selection is now [start] to [end] of [paragraph]; a [paragraph] of -1 means it is gone. */
    fun selectionChanged(
        paragraph: Int,
        start: Int,
        end: Int,
    )

    /** The reader chose [action] on the selection [start] to [end] of [paragraph], whose text is [text]. */
    fun selectionAction(
        action: SelectionAction,
        paragraph: Int,
        start: Int,
        end: Int,
        text: String,
    )
}

/** The decorations a view draws: per paragraph, the marks by id and whether the page is a dark one (it needs a stronger fill). */
internal class DecorationSet(
    val byParagraph: Map<Int, List<ProseDecoration>>,
    val marks: Map<String, NovelMark>,
    val darkPage: Boolean,
) {
    /** Whether there is nothing to draw. */
    val isEmpty: Boolean get() = byParagraph.isEmpty()

    /** The set that draws nothing. */
    companion object {
        /** No marks and no hits. */
        val None: DecorationSet = DecorationSet(emptyMap(), emptyMap(), false)
    }
}

// The gap after a paragraph inside a page: the line that ends it grows by it. The paginator adds the gap in points, so the text view
// has to add exactly the same, and does so on the last line of the paragraph, which is the one whose end is the end of this span.
private class ParagraphGapSpan(
    private val extraPx: Int,
) : LineHeightSpan {
    override fun chooseHeight(
        text: CharSequence,
        start: Int,
        end: Int,
        spanstartv: Int,
        lineHeight: Int,
        fm: FontMetricsInt,
    ) {
        val spanEnd = (text as? Spanned)?.getSpanEnd(this) ?: return
        if (end >= spanEnd) {
            fm.descent += extraPx
            fm.bottom += extraPx
        }
    }
}

// A fill behind the characters of a run: a highlighter mark, a find hit or the current hit.
private class FillSpan(
    argb: Int,
) : BackgroundColorSpan(argb)

// An underline or a wavy underline of a mark. Android cannot colour or wave its own, so the view draws it in onDraw.
private class LineMarkSpan(
    val argb: Int,
    val wavy: Boolean,
) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) = Unit
}

/**
 * One page of a paged novel, or one paragraph of a scrolling one: a non editable `TextView` of the text of its slices, set up by
 * [NovelLayouts.apply] with the spec the measurer used, so it breaks lines where the paginator measured (ADR 0017). Decorations are
 * spans merged by the shared `ProseDecorations`; a selection is kept to one paragraph and reported as a `Selection`; and the view is
 * selectable only while the renderer says so (`NovelSelection.selectable`), because the platform's selection takes the long press.
 */
internal class ProsePageView(
    context: Context,
    private val host: ProsePageHost,
) : AppCompatTextView(context) {
    private val density = context.resources.displayMetrics.density
    private val lines = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val wave = Path()
    private var shown: PageText? = null
    private var decorations: DecorationSet = DecorationSet.None
    private var pageDecorations: List<ProseDecoration> = emptyList()
    private var anchorSegment: PageSegment? = null
    private var clamping = false
    private var selectable = false
    private var bleedLeft = 0
    private var bleedTop = 0
    private var reportedSelection = false

    /** The text this view shows, or null before it is bound. */
    val page: PageText? get() = shown

    /** The padding to each side the bleed took, which the parent adds to the width it measures this view at, in px. */
    val bleedXPx: Int get() = bleedLeft

    /** The padding above the text the bleed took, which the parent lifts this view by, in px. */
    val bleedYPx: Int get() = bleedTop

    init {
        isClickable = false
        isLongClickable = false
        isFocusable = false
        setTextIsSelectable(false)
        customSelectionActionModeCallback = SelectionMenu()
    }

    /**
     * Shows [text] set up as [style] and padded by the given bleed in pixels, with [decorations] drawn on it. [selectable] is the
     * renderer's `NovelSelection.selectable`.
     */
    fun bind(
        text: PageText,
        style: ProseStyle,
        bleed: PageBleed,
        decorations: DecorationSet,
        selectable: Boolean,
    ) {
        shown = text
        anchorSegment = null
        this.decorations = decorations
        bleedLeft = Bleed.px(bleed.horizontal, density)
        bleedTop = Bleed.px(bleed.top, density)
        val bleedBottom = Bleed.px(bleed.bottom, density)
        setPadding(bleedLeft, bleedTop, bleedLeft, bleedBottom)
        NovelLayouts.apply(this, style.typeface, style.spec)
        setTextColor(style.ink)
        highlightColor = Decorations.withAlpha(style.ink and COLOR_MASK, SELECTION_ALPHA)
        val spannable = SpannableStringBuilder(text.text)
        for (segment in text.segments) {
            if (segment.spacingAfter && style.gapSpanPx > 0) {
                spannable.setSpan(
                    ParagraphGapSpan(style.gapSpanPx),
                    segment.textStart,
                    segment.textEnd + 1,
                    Spanned.SPAN_INCLUSIVE_EXCLUSIVE,
                )
            }
        }
        setText(spannable, BufferType.SPANNABLE)
        if (selectable != this.selectable) {
            this.selectable = selectable
            setTextIsSelectable(selectable)
            // The selectable flag installs a movement method and a focus; the view must still never take a tap away from the renderer.
            isLongClickable = selectable
        }
        paintDecorations()
    }

    /** Redraws the marks and the find hits of the text already shown, without laying it out again. */
    fun redecorate(decorations: DecorationSet) {
        this.decorations = decorations
        if (shown != null) paintDecorations()
    }

    /** Drops the text, the selection and the decorations, for a view going back to the pool. */
    fun unbind() {
        shown = null
        anchorSegment = null
        reportedSelection = false
        pageDecorations = emptyList()
        if (selectable && text is Spannable) Selection.removeSelection(text as Spannable)
    }

    private fun paintDecorations() {
        val page = shown ?: return
        val spannable = text as? Spannable ?: return
        for (old in spannable.getSpans(0, spannable.length, FillSpan::class.java)) spannable.removeSpan(old)
        for (old in spannable.getSpans(0, spannable.length, LineMarkSpan::class.java)) spannable.removeSpan(old)
        pageDecorations = SliceText.decorations(page, decorations.byParagraph)
        if (pageDecorations.isEmpty()) {
            invalidate()
            return
        }
        for (run in ProseDecorations.runs(spannable.length, pageDecorations)) {
            if (run.tags.isEmpty()) continue
            val look = Decorations.look(run.tags, decorations.marks, decorations.darkPage)
            if (look.background != 0) spannable.setSpan(FillSpan(look.background), run.start, run.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            look.underline?.let { spannable.setSpan(LineMarkSpan(it.argb, it.wavy), run.start, run.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
        invalidate()
    }

    /** The id of the mark under the point ([x], [y]) of this view, or null. */
    fun markAt(
        x: Float,
        y: Float,
    ): String? {
        if (pageDecorations.isEmpty()) return null
        val layout = layout ?: return null
        val lx = x - totalPaddingLeft
        val ly = y - totalPaddingTop
        if (ly < 0 || ly >= layout.height) return null
        val line = layout.getLineForVertical(ly.toInt())
        if (lx < layout.getLineLeft(line) || lx > layout.getLineRight(line)) return null
        var offset = layout.getOffsetForHorizontal(line, lx)
        // The nearest boundary can be the one after the character under the finger.
        if (offset > layout.getLineStart(line) && lx < layout.getPrimaryHorizontal(offset)) offset--
        return Decorations.markAt(pageDecorations, offset)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val layout = layout ?: return
        val spanned = text as? Spanned ?: return
        if (pageDecorations.isEmpty()) return
        val marks = spanned.getSpans(0, spanned.length, LineMarkSpan::class.java)
        if (marks.isEmpty()) return
        canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        for (mark in marks) drawLineMark(canvas, layout, mark, spanned.getSpanStart(mark), spanned.getSpanEnd(mark))
        canvas.restore()
    }

    private fun drawLineMark(
        canvas: Canvas,
        layout: Layout,
        mark: LineMarkSpan,
        start: Int,
        end: Int,
    ) {
        if (end <= start) return
        lines.color = mark.argb
        lines.strokeWidth = LINE_DP * density
        val first = layout.getLineForOffset(start)
        val last = layout.getLineForOffset(end - 1)
        for (line in first..last) {
            val from = if (line == first) layout.getPrimaryHorizontal(start) else layout.getLineLeft(line)
            val to = if (line == last) layout.getPrimaryHorizontal(end) else layout.getLineRight(line)
            val left = min(from, to)
            val right = max(from, to)
            val y = layout.getLineBaseline(line) + max(LINE_DROP_DP * density, paint.textSize * LINE_DROP_EM)
            if (mark.wavy) wavyLine(canvas, left, right, y) else canvas.drawLine(left, y, right, y, lines)
        }
    }

    private fun wavyLine(
        canvas: Canvas,
        left: Float,
        right: Float,
        y: Float,
    ) {
        val half = WAVE_DP * density
        val amplitude = WAVE_AMPLITUDE_DP * density
        wave.rewind()
        wave.moveTo(left, y)
        var x = left
        var up = true
        while (x < right) {
            val next = min(x + half, right)
            wave.quadTo((x + next) / 2, if (up) y - amplitude else y + amplitude, next, y)
            x = next
            up = !up
        }
        canvas.drawPath(wave, lines)
    }

    override fun onSelectionChanged(
        selStart: Int,
        selEnd: Int,
    ) {
        super.onSelectionChanged(selStart, selEnd)
        if (!selectable || clamping) return
        val page = shown ?: return
        val from = min(selStart, selEnd)
        val to = max(selStart, selEnd)
        if (from < 0 || from == to) {
            anchorSegment = null
            // Binding a page resets the selection too, and that is not news.
            if (reportedSelection) host.selectionChanged(NO_SELECTION, 0, 0)
            reportedSelection = false
            return
        }
        reportedSelection = true
        // The segment the selection began in keeps it: dragging a handle into the next paragraph stops at the paragraph's end.
        val segment = anchorSegment ?: page.segmentAt(from).also { anchorSegment = it } ?: return
        val a = from.coerceIn(segment.textStart, segment.textEnd)
        val b = to.coerceIn(a, segment.textEnd)
        if (a != from || b != to) {
            val spannable = text as? Spannable ?: return
            clamping = true
            try {
                Selection.setSelection(spannable, a, b)
            } finally {
                clamping = false
            }
        }
        host.selectionChanged(segment.paragraph, page.paragraphOffset(segment, a), page.paragraphOffset(segment, b))
    }

    private fun currentSelection(): Triple<PageSegment, Int, Int>? {
        val page = shown ?: return null
        val from = min(selectionStart, selectionEnd)
        val to = max(selectionStart, selectionEnd)
        if (from < 0 || from == to) return null
        val segment = anchorSegment ?: page.segmentAt(from) ?: return null
        return Triple(segment, from.coerceIn(segment.textStart, segment.textEnd), to.coerceIn(segment.textStart, segment.textEnd))
    }

    // The menu of a selection: Highlight, Note, Copy and Share as Card, and nothing of the system's own.
    private inner class SelectionMenu : ActionMode.Callback {
        override fun onCreateActionMode(
            mode: ActionMode,
            menu: Menu,
        ): Boolean {
            menu.clear()
            val resources = context.resources
            menu.add(Menu.NONE, ID_HIGHLIGHT, ORDER_HIGHLIGHT, resources.getString(R.string.reader_novel_menu_highlight))
            menu.add(Menu.NONE, ID_NOTE, ORDER_NOTE, resources.getString(R.string.reader_novel_menu_note))
            menu.add(Menu.NONE, ID_COPY, ORDER_COPY, resources.getString(R.string.reader_novel_menu_copy))
            menu.add(Menu.NONE, ID_SHARE, ORDER_SHARE, resources.getString(R.string.reader_novel_menu_share_card))
            return true
        }

        override fun onPrepareActionMode(
            mode: ActionMode,
            menu: Menu,
        ): Boolean = false

        override fun onActionItemClicked(
            mode: ActionMode,
            item: MenuItem,
        ): Boolean {
            val page = shown ?: return false
            val (segment, from, to) = currentSelection() ?: return false
            val action =
                when (item.itemId) {
                    ID_HIGHLIGHT -> SelectionAction.Highlight
                    ID_NOTE -> SelectionAction.Note
                    ID_COPY -> SelectionAction.Copy
                    ID_SHARE -> SelectionAction.ShareCard
                    else -> return false
                }
            val start = page.paragraphOffset(segment, from)
            val end = page.paragraphOffset(segment, to)
            host.selectionAction(action, segment.paragraph, start, end, page.text.substring(from, to))
            if (action == SelectionAction.Copy) copy(page.text.substring(from, to))
            mode.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) = Unit

        private fun copy(text: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
        }
    }

    private companion object {
        const val NO_SELECTION = -1
        const val COLOR_MASK = 0x00FFFFFF
        const val SELECTION_ALPHA = 0.28
        const val LINE_DP = 2f
        const val LINE_DROP_DP = 2f
        const val LINE_DROP_EM = 0.1f
        const val WAVE_DP = 3f
        const val WAVE_AMPLITUDE_DP = 1.5f
        const val ID_HIGHLIGHT = 1
        const val ID_NOTE = 2
        const val ID_COPY = 3
        const val ID_SHARE = 4
        const val ORDER_HIGHLIGHT = 10
        const val ORDER_NOTE = 20
        const val ORDER_COPY = 30
        const val ORDER_SHARE = 40
    }
}
