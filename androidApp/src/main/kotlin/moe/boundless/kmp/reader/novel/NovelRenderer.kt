package moe.boundless.kmp.reader.novel

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderLanding
import moe.boundless.feature.reader.rules.NovelSelection
import moe.boundless.kmp.reader.comic.DimmerView
import moe.boundless.kmp.reader.comic.FlashView
import moe.boundless.kmp.reader.comic.TapEvents

/**
 * The novel body made of views (ADR 0017). It owns the root, the dimmer and the flash, swaps the paged and the scrolling layout when
 * the reading mode changes, and turns what the holder says (the text, the settings, a command) into the layout, and what the views
 * measure (the viewport, a tap, a selection, a pull) into the events the holder decides on. The renderer lays out and the holder
 * decides; it runs on the main thread, and measuring and pagination are off it.
 */
internal class NovelRenderer(
    val context: Context,
    val deps: NovelDeps,
    val ui: NovelUiState,
    private val sendEvent: (ReaderEvent) -> Unit,
) : NovelRootEvents,
    ProsePageHost {
    val density: Float = context.resources.displayMetrics.density
    val scope = CoroutineScope(SupervisorJob() + deps.dispatchers.main)

    /** The view the composable hosts. */
    val root = NovelRootView(context, this)

    private val dimmer = DimmerView(context)
    private val flashView = FlashView(context)
    private val cache = DecorationCache()
    private var current: NovelInput? = null
    private var mode: NovelMode? = null
    private var pagedNow: Boolean? = null
    private var touchingNow = false
    private var noteInFlight = false

    /** The input now in force. Only valid after the first [update]. */
    val input: NovelInput get() = checkNotNull(current) { "the novel renderer was used before its first update" }

    /** The pixels the top system bar or the display cutout takes. */
    var cutoutTopPx: Int = 0
        private set

    /** The marks and hits to draw now. */
    val decorations: DecorationSet get() = cache.set

    /** The renderer as the host of its text views. */
    val prose: ProsePageHost get() = this

    /** Whether the text can be selected (`NovelSelection.selectable`): Show Actions On Long Tap is on. */
    val selectable: Boolean get() = NovelSelection.selectable(input.settings, deps.device)

    init {
        root.addView(dimmer, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(flashView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Sends [event] to the holder. */
    fun send(event: ReaderEvent) = sendEvent(event)

    // Where this renderer, made again over a reader that stayed open, goes first; a mode takes it once (takeResume).
    private var resume: ReaderLanding? = null

    /** The resume landing, once: null after the first call. */
    fun takeResume(): ReaderLanding? = resume.also { resume = null }

    /** Takes the input of one composition. */
    fun update(next: NovelInput) {
        val before = current
        current = next
        if (before == null && next.text.landing == null) resume = next.resume
        val changed = cache.update(next.text, next.page.isDark, next.reading)
        val paged = next.settings.readingMode.isPaged
        if (pagedNow != paged) switchMode(paged)
        root.setBackgroundColor(next.page.background)
        dimmer.show(NovelOverlays.dimmer(next.settings))
        val active = mode ?: return
        active.update(before, next)
        if (changed && before != null) active.redecorate()
        if (before != null && before.text.chapterId != next.text.chapterId) {
            ui.editMarkId = null
        }
    }

    private fun switchMode(paged: Boolean) {
        mode?.let {
            it.release()
            root.removeView(it.view)
        }
        val made = if (paged) PagedMode(this) else ScrollMode(this)
        root.addView(made.view, 0)
        mode = made
        pagedNow = paged
        ui.loading = false
        ui.pull = null
    }

    /** The face of the settings' font, loaded once. */
    fun typeface(): Typeface = NovelFontFaces.typeface(context, input.settings.font)

    /** The layout spec of the settings: the size in pixels from sp, the spacing and justification. */
    fun spec(): LayoutSpec {
        val settings = input.settings
        val sp = NovelMetrics.textSizeSp(settings, deps.device.isLargeWindow).toFloat()
        val px = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        return LayoutSpec.of(settings, px)
    }

    /** Runs the e-ink flash. */
    fun flash() = flashView.flash(NovelOverlays.flash(input.settings))

    /** Whether motion plays at all: animators are on and e-ink mode is not. */
    fun motion(): Boolean = ValueAnimator.areAnimatorsEnabled() && !NovelOverlays.einkActive(input.settings, deps.device.supportsEink)

    /** Whether a page turn animates: the setting asks for it and motion plays. */
    fun animates(): Boolean = input.settings.animatePageTransitions && motion()

    // The root's events
    override fun tapped(
        x: Float,
        y: Float,
        longTap: Boolean,
        secondary: Boolean,
    ) {
        val state = current ?: return
        if (!longTap && !secondary) {
            // A tap on a marked stretch opens the mark, as the Flutter span's recognizer did, and is not a tap on the page.
            val mark = mode?.markAt(x, y)
            if (mark != null) {
                ui.editMarkId = mark
                return
            }
        }
        // With text selectable the platform owns the long press, so the reader hears no long tap.
        if (longTap && selectable) return
        send(TapEvents.tap(x, y, root.width, root.height, longTap, secondary, state.text.chapterId, mode?.currentPage()))
    }

    override fun pointer(touch: Boolean) {
        mode?.pointer(touch)
    }

    override fun touching(touching: Boolean) {
        if (touching == touchingNow) return
        touchingNow = touching
        if (touching) mode?.gestureStarted()
        mode?.touching(touching)
        send(ReaderEvent.TouchingPages(touching))
    }

    override fun gestureEnded(dragged: Boolean) {
        mode?.gestureEnded(dragged)
    }

    override fun insets(topPx: Int) {
        if (topPx == cutoutTopPx) return
        cutoutTopPx = topPx
        if (current != null) mode?.layoutChanged()
    }

    // The selection and its menu
    override fun selectionChanged(
        paragraph: Int,
        start: Int,
        end: Int,
    ) {
        // The note editor takes the window's focus and the selection with it; the held selection must outlive that.
        if (paragraph < 0 && noteInFlight) return
        send(ReaderEvent.Selection(paragraph, start, end))
    }

    override fun selectionAction(
        action: SelectionAction,
        paragraph: Int,
        start: Int,
        end: Int,
        text: String,
    ) {
        // The held selection is refreshed first: the events below work on it.
        send(ReaderEvent.Selection(paragraph, start, end))
        when (action) {
            SelectionAction.Highlight -> {
                send(ReaderEvent.AddHighlight)
            }

            SelectionAction.Note -> {
                noteInFlight = true
                ui.noteQuote = text
            }

            SelectionAction.ShareCard -> {
                send(ReaderEvent.ShareAsCard())
            }

            SelectionAction.Copy -> {
                // The view already put the text on the clipboard.
            }
        }
    }

    /** The note editor returned [text]; a blank one makes nothing. */
    fun noteSaved(text: String) {
        noteInFlight = false
        ui.noteQuote = null
        send(ReaderEvent.AddNote(text))
    }

    /** The note editor was dismissed. */
    fun noteCancelled() {
        noteInFlight = false
        ui.noteQuote = null
        send(ReaderEvent.Selection(-1, 0, 0))
    }

    /** Frees everything: the pagination, the animations, the views' adapters. Called when the body leaves the composition. */
    fun release() {
        mode?.release()
        mode = null
        scope.cancel()
    }

    /** The view of the layout in use, for tests of the composable's tree. */
    val modeView: View? get() = mode?.view
}
