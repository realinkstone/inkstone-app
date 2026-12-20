package app.inkstone.ios.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkText
import moe.boundless.core.model.reader.ChapterNavigationSettings
import moe.boundless.core.model.reader.ChapterPullState
import moe.boundless.core.model.reader.PullDirection
import moe.boundless.core.model.reader.PullOrb
import moe.boundless.core.model.reader.PullToChange
import moe.boundless.feature.reader.ReaderEvent
import platform.UIKit.UIImpactFeedbackGenerator
import platform.UIKit.UIImpactFeedbackStyle
import kotlin.math.abs

/**
 * A drag past the first or the last page. The pages report what their scroll could not use through [connection]; past the end that
 * is the pull, in pixels. While the finger is down the hint grows, and when it lifts the holder hears the release: Pull mode sends
 * `PullReleased` once the pull was long enough, a paged layout in the other modes sends `PagedOverscroll`.
 */
@Stable
internal class ChapterPull(
    private val density: Float,
    private val paged: Boolean,
) {
    private val pull = PullToChange()
    private var navigation = ChapterNavigationSettings()
    private var px = 0f
    private var armed = false

    /** The sign that turns a scroll delta into a pull: negative for a strip or a left to right pager, positive right to left. */
    var forwardSign: Float = -1f

    /** Whether the pull runs along x (a horizontal pager) rather than y. */
    var horizontal: Boolean = false

    var hint by mutableStateOf<ChapterPullState?>(null)
        private set

    fun configure(
        settings: ChapterNavigationSettings,
        canPrevious: Boolean,
        canNext: Boolean,
    ) {
        navigation = settings
        pull.enabled = settings.isPull
        pull.threshold = settings.pullThreshold
        pull.canPrevious = canPrevious
        pull.canNext = canNext
    }

    val connection: NestedScrollConnection =
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source != NestedScrollSource.UserInput || px == 0f) return Offset.Zero
                // A finger going back gives the pull back first.
                val f = forward(available)
                if (px > 0f && f < 0f) set((px + f).coerceAtLeast(0f))
                if (px < 0f && f > 0f) set((px + f).coerceAtMost(0f))
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val f = forward(available)
                    if (f != 0f) set(px + f)
                }
                return Offset.Zero
            }
        }

    private fun forward(delta: Offset): Float = (if (horizontal) delta.x else delta.y) * forwardSign

    private fun set(next: Float) {
        px = next
        pull.set((px / density).toDouble())
        hint = pull.state
        val now = pull.armed != null
        if (now && !armed && PullToChange.ticks(navigation.pullHaptics, hapticsAvailable = true, touch = true)) {
            UIImpactFeedbackGenerator(UIImpactFeedbackStyle.UIImpactFeedbackStyleLight).impactOccurred()
        }
        armed = now
    }

    /** The finger lifted: the holder hears what the pull came to, and it starts over. */
    fun lift(send: (ReaderEvent) -> Unit) {
        if (px == 0f) return
        val distance = abs(px / density).toDouble()
        val forward = px > 0f
        val fired = pull.release()
        when {
            navigation.isPull -> {
                fired?.let { send(ReaderEvent.PullReleased(it, distance)) }
            }

            paged -> {
                send(ReaderEvent.PagedOverscroll(forward, distance))
            }

            else -> {}
        }
        pull.start()
        px = 0f
        armed = false
        hint = null
    }
}

/** Watches the fingers on the pages without taking them: [onTouch] hears the first one down and the last one up. */
internal fun Modifier.touchWatch(onTouch: (Boolean) -> Unit): Modifier =
    pointerInput(Unit) {
        awaitPointerEventScope {
            var down = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val now = event.changes.any { it.pressed }
                if (now != down) {
                    down = now
                    onTouch(now)
                }
            }
        }
    }

/** The pill that grows from the edge as the reader pulls: the chapter it leads to, and Release to open once letting go would. */
@Composable
internal fun BoxScope.ChapterPullHint(
    hint: ChapterPullState?,
    nextLabel: String?,
    previousLabel: String?,
    insets: PaddingValues,
) {
    val shown = hint ?: return
    val c = Ink.colors
    val next = shown.direction == PullDirection.Next
    Box(
        Modifier
            .align(if (next) Alignment.BottomCenter else Alignment.TopCenter)
            .padding(top = insets.calculateTopPadding() + 24.dp, bottom = insets.calculateBottomPadding() + 24.dp)
            .width(PullOrb.width(shown.progress).dp)
            .height(PullOrb.HEIGHT.dp)
            .clip(InkShapes.Pill)
            .background(if (shown.armed) c.seal else c.tile)
            .border(1.dp, if (shown.armed) c.seal else c.hairline, InkShapes.Pill),
        Alignment.Center,
    ) {
        Column(
            Modifier.alpha(PullOrb.labelOpacity(shown.progress).toFloat()).padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val ink = if (shown.armed) c.onSeal else c.ink
            BasicText(PullToChange.caption(shown).uppercase(), style = InkText.kicker().copy(color = ink.copy(alpha = 0.75f)), maxLines = 1)
            BasicText(
                PullToChange.title(shown, if (next) nextLabel else previousLabel),
                style = InkText.title().copy(color = ink),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
