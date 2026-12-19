package moe.boundless.feature.reader.session

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.HideSensitivity
import moe.boundless.feature.reader.rules.ChromeAutoHide

/**
 * Runs the chrome's auto hide for the holder: the countdown rules of [ChromeAutoHide] and the one delayed task that hides the
 * controls. The task exists only while the controls are shown and nothing holds them, so an idle reader has no wake ups. Used on
 * [lane] only. [publish] writes the visibility into the state.
 */
internal class ChromeDriver(
    private val scope: CoroutineScope,
    private val lane: CoroutineDispatcher,
    private val now: () -> Long,
    private val sensitivity: () -> HideSensitivity,
    private val publish: (visible: Boolean) -> Unit,
) : ChromeControl {
    private val timer = ChromeAutoHide(visible = true)
    private var job: Job? = null

    /** Whether the controls are shown. */
    val visible: Boolean get() = timer.visible

    /** The controls are up when the reader opens, and the countdown starts then. */
    fun start() {
        timer.show(now())
        reschedule()
    }

    override fun toggle() {
        timer.toggle(now())
        publishAndReschedule()
    }

    /** Shows ([show]) or hides the controls for a scroll direction, leaving the state alone when it already matches. */
    fun reveal(show: Boolean) {
        if (timer.visible == show) return
        if (show) timer.show(now()) else timer.hide()
        publishAndReschedule()
    }

    override fun activity() {
        timer.activity(now())
        reschedule()
    }

    /** A sheet or dialog opened ([held]) or closed: the countdown waits for it. */
    fun hold(held: Boolean) {
        if (held) timer.hold() else timer.release(now())
        reschedule()
    }

    /** A Mac pointer entered or left the band near a window edge: in it the controls show and stay. */
    fun hoverEdge(inEdge: Boolean) {
        timer.hoverEdge(inEdge, now())
        if (inEdge && !timer.visible) timer.show(now())
        publishAndReschedule()
    }

    /** Arms the one delayed task again, after anything that moved the deadline or the setting behind it. */
    fun reschedule() {
        job?.cancel()
        job = null
        val level = sensitivity()
        if (timer.hideAt(level) == null) return
        job =
            scope.launch(lane) {
                while (true) {
                    val pending = timer.hideAt(level) ?: return@launch
                    val wait = pending - now()
                    if (wait > 0) {
                        delay(wait)
                    } else {
                        if (timer.hideIfDue(level, now())) publish(false)
                        return@launch
                    }
                }
            }
    }

    /** Cancels the task. The holder is going away. */
    fun stop() {
        job?.cancel()
        job = null
    }

    private fun publishAndReschedule() {
        publish(timer.visible)
        reschedule()
    }
}
