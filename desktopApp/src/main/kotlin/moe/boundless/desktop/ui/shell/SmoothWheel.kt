package moe.boundless.desktop.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.util.fastForEach
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import moe.boundless.desktop.platform.HostOs
import java.awt.Component
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.lang.reflect.Proxy
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * How the wheel moves a page, as one pure set of numbers. A notch is worth [LINE_DP] per line of the Windows setting, the glide is an
 * exponential approach (a fast start that settles with a short tail, the feel of a Mac), and it never gets further ahead than
 * [MAX_BACKLOG_DP].
 */
internal object WheelFeel {
    /**
     * What one unit of a Mac's wheel rotation moves, as Compose's own Mac rules do: the system already sends distances, with its own
     * acceleration and momentum, so the Windows lines setting and the glide have no place there.
     */
    const val MAC_UNIT_DP = 10f

    /** A wheel line in dp: three lines (the Windows default) are 108 dp, close to what a browser scrolls. */
    const val LINE_DP = 36f

    /** The time constant of the glide: it covers 63 percent of what is left in this long, and 95 percent in three times it. */
    const val GLIDE_MILLIS = 80f

    /** The most a spinning wheel may bank ahead of the page, so letting go stops soon. */
    const val MAX_BACKLOG_DP = 4_000f

    /** A frame longer than this is a hitch: the glide moves as if it were this long, so the page does not leap afterwards. */
    const val MAX_FRAME_MILLIS = 48f

    /** Under this many pixels left the glide ends where it is. */
    const val SETTLE_PX = 0.4f

    /** How far one notch moves the page in px, for [lines] of the Windows setting at [density]. */
    fun notchPx(
        lines: Int,
        density: Float,
    ): Float = lines.coerceAtLeast(1) * LINE_DP * density
}

/** The glide of one axis: the distance still to go, spent a part of it at a time. Pure, so a test steps it by hand. */
internal class WheelGlide(
    private val glideMillis: Float = WheelFeel.GLIDE_MILLIS,
) {
    /** The pixels the wheel has asked for that the page has not moved yet. */
    var remaining: Float = 0f
        private set

    val active: Boolean get() = remaining != 0f

    /** Drops what is left, so the page stops where it is. */
    fun cancel() {
        remaining = 0f
    }

    /** Adds [px] to the distance to go. A turn the other way drops what was left, so the page answers at once. */
    fun add(
        px: Float,
        maxBacklogPx: Float,
    ) {
        remaining = if (px * remaining < 0f) px else (remaining + px).coerceIn(-maxBacklogPx, maxBacklogPx)
    }

    /** Moves for [millis] and returns the pixels to scroll by now. */
    fun step(millis: Float): Float {
        if (remaining == 0f) return 0f
        if (abs(remaining) <= WheelFeel.SETTLE_PX) return remaining.also { remaining = 0f }
        val moved = remaining * (1f - exp(-millis.coerceIn(0f, WheelFeel.MAX_FRAME_MILLIS) / glideMillis))
        remaining -= moved
        return moved
    }
}

/** A wheel event the glide made: it carries its distance, so the scrollables take it as it is. */
internal class GlideWheelEvent(
    source: Component,
    time: Long,
    modifiers: Int,
    x: Int,
    y: Int,
    val pixels: Float,
    val horizontal: Boolean,
) : MouseWheelEvent(
        source,
        MouseEvent.MOUSE_WHEEL,
        time,
        modifiers,
        x,
        y,
        x,
        y,
        0,
        false,
        WHEEL_UNIT_SCROLL,
        1,
        if (pixels < 0f) -1 else 1,
        pixels.toDouble() / WheelFeel.LINE_DP,
    )

/**
 * The scroll rules every list in the window follows. A notch is [WheelFeel.notchPx] of the Windows lines setting, a page at a time
 * when Windows says so, and the events the glide makes carry their own distance. [animated] is false under Reduce Motion, when
 * every event is applied as it comes.
 *
 * Compose keeps its `ScrollConfig` to itself (the interface and its composition local are internal to the library, public only in
 * the compiled class), so [WheelConfigBridge] hands this to it through a proxy, and a library that no longer looks like this one
 * simply leaves the glide off.
 */
internal class WindowScrollConfig(
    private val animated: Boolean,
    private val mac: Boolean = HostOs.current == HostOs.MacOs,
    private val lines: () -> Int,
) {
    fun smooth(): Boolean = animated && !mac

    fun precise(event: Any?): Boolean {
        if (mac) return true
        val awt = (event as? PointerEvent)?.nativeEvent as? MouseWheelEvent ?: return false
        return awt is GlideWheelEvent || isFineRotation(awt)
    }

    /** The scroll for [event] over a list [width] by [height] px, as an offset: negative is forward, as a drag in the other direction. */
    fun delta(
        density: Float,
        event: PointerEvent,
        width: Int,
        height: Int,
    ): Offset {
        val awt = event.nativeEvent as? MouseWheelEvent
        if (awt is GlideWheelEvent) {
            return if (awt.horizontal) Offset(-awt.pixels, 0f) else Offset(0f, -awt.pixels)
        }
        var x = 0f
        var y = 0f
        event.changes.fastForEach {
            x += it.scrollDelta.x
            y += it.scrollDelta.y
        }
        if (awt != null && awt.isShiftDown && x == 0f) {
            x = y
            y = 0f
        }
        if (mac) {
            val unit = WheelFeel.MAC_UNIT_DP * density
            return Offset(-x * unit, -y * unit)
        }
        val byPage = awt?.scrollType == MouseWheelEvent.WHEEL_BLOCK_SCROLL || lines() == 0
        return if (byPage) {
            Offset(-sign(x) * width, -sign(y) * height)
        } else {
            val notch = WheelFeel.notchPx(lines(), density)
            Offset(-x * notch, -y * notch)
        }
    }
}

/** Hands a [WindowScrollConfig] to Compose Desktop's wheel handling through a proxy of its `ScrollConfig`, or says it cannot. */
internal object WheelConfigBridge {
    private const val CONFIG = "androidx.compose.foundation.gestures.ScrollConfig"
    private const val LOCAL_HOLDER = "androidx.compose.foundation.gestures.DesktopScrollable_desktopKt"

    /** The composition local Compose reads its wheel rules from, or null when this library has none. */
    @Suppress("UNCHECKED_CAST")
    val local: ProvidableCompositionLocal<Any?>? by lazy {
        runCatching {
            Class.forName(LOCAL_HOLDER).getMethod("getLocalScrollConfig").invoke(null) as ProvidableCompositionLocal<Any?>
        }.getOrNull()
    }

    /** A `ScrollConfig` that asks [config], or null when Compose has no such interface. */
    fun proxy(
        config: WindowScrollConfig,
        density: () -> Float,
    ): Any? =
        runCatching {
            val type = Class.forName(CONFIG)
            Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { self, method, args ->
                when {
                    method.name == "isSmoothScrollingEnabled" -> {
                        config.smooth()
                    }

                    method.name == "isPreciseWheelScroll" -> {
                        config.precise(args?.firstOrNull())
                    }

                    method.name.startsWith("calculateMouseWheelScroll") -> {
                        // (Density, PointerEvent, IntSize as a long): the answer is an Offset as a long.
                        val size = args[2] as Long
                        val offset = config.delta(density(), args[1] as PointerEvent, (size shr 32).toInt(), size.toInt())
                        offset.packedValue
                    }

                    method.name == "hashCode" -> {
                        System.identityHashCode(self)
                    }

                    method.name == "equals" -> {
                        self === args?.firstOrNull()
                    }

                    method.name == "toString" -> {
                        "WindowScrollConfig"
                    }

                    else -> {
                        null
                    }
                }
            }
        }.getOrNull()
}

/** A turn of a touchpad or a free spinning wheel: less than a notch, which Windows already eases, so it goes through as it is. */
internal fun isFineRotation(event: MouseWheelEvent): Boolean = abs(event.preciseWheelRotation) < FINE_ROTATION_BELOW

private const val FINE_ROTATION_BELOW = 0.99

/** Where the last wheel event was, and the window part that takes the glide's events. Touched only on the UI thread. */
private class WheelTarget {
    var component: Component? = null
    var x = 0
    var y = 0
    var modifiers = 0

    /** The pointer position (in the layer) of the last wheel event. */
    var at: Offset = Offset.Zero
}

/** Whether a pointer now at [now] has left the list the wheel last turned at [from]: it moved more than [slackPx] away. */
internal fun leftWheelTarget(
    from: Offset,
    now: Offset,
    slackPx: Float,
): Boolean = (now - from).getDistance() > slackPx

private const val TARGET_SLACK_DP = 32f

/**
 * Smooth wheel scrolling for the whole window, from one place. A notch of a mouse wheel is taken before the lists see it and spread
 * over the next few frames as a short ease out glide, sent on to the list under the pointer as small scroll events. Nothing in a
 * page changes. Shift scrolls sideways, Control and Alt leave the wheel to the page (the reader zooms with it), a touchpad's fine
 * turns go through untouched because Windows already eases them, and [glide] false (the reader, which turns its pages by the wheel)
 * or Reduce Motion leaves every event as it is.
 */
@Composable
internal fun WheelScrollLayer(
    glide: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val reduce = LocalReduceMotion.current
    val densityState = rememberUpdatedState(LocalDensity.current.density)
    val lines = remember { intArrayOf(SystemMotion.wheelLines()) }
    val config = remember(reduce) { WindowScrollConfig(animated = !reduce) { lines[0] } }
    val proxy = remember(config) { if (WheelSwitches.off) null else WheelConfigBridge.proxy(config) { densityState.value } }
    val provided = WheelConfigBridge.local?.let { local -> proxy?.let { arrayOf(local provides it) } } ?: emptyArray()
    val active = glide && !reduce && provided.isNotEmpty() && HostOs.current != HostOs.MacOs
    val glideX = remember { WheelGlide() }
    val glideY = remember { WheelGlide() }
    val target = remember { WheelTarget() }
    val wake = remember { Channel<Unit>(Channel.CONFLATED) }
    val probe = remember { WheelProbe.create() }

    LaunchedEffect(Unit) {
        while (true) {
            delay(LINES_POLL_MILLIS)
            lines[0] = SystemMotion.wheelLines()
        }
    }
    if (active) {
        LaunchedEffect(Unit) {
            var last = 0L
            while (true) {
                wake.receive()
                last = 0L
                while (glideX.active || glideY.active) {
                    withFrameNanos { now ->
                        val millis = if (last == 0L) FIRST_FRAME_MILLIS else (now - last) / NANOS_PER_MILLI
                        last = now
                        val component = target.component
                        val dx = glideX.step(millis)
                        val dy = glideY.step(millis)
                        if (component != null) {
                            if (dx != 0f) component.dispatchEvent(glideEvent(component, target, dx, true))
                            if (dy != 0f) component.dispatchEvent(glideEvent(component, target, dy, false))
                        }
                    }
                }
            }
        }
    }
    if (probe != null) LaunchedEffect(Unit) { probe.run() }

    CompositionLocalProvider(*provided) {
        Box(
            modifier.pointerInput(active, probe) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Move && (glideX.active || glideY.active)) {
                            // The glide goes on at the place of the last wheel turn: a pointer that has moved elsewhere ends it.
                            val slack = TARGET_SLACK_DP * densityState.value
                            if (leftWheelTarget(target.at, event.changes.first().position, slack)) {
                                glideX.cancel()
                                glideY.cancel()
                            }
                            continue
                        }
                        if (event.type != PointerEventType.Scroll) continue
                        val awt = event.nativeEvent as? MouseWheelEvent ?: continue
                        if (awt is GlideWheelEvent) continue
                        probe?.wheel()
                        val mods = event.keyboardModifiers
                        val leftToPage = mods.isCtrlPressed || mods.isAltPressed || mods.isMetaPressed
                        val own = active && !leftToPage && awt.scrollType == MouseWheelEvent.WHEEL_UNIT_SCROLL && lines[0] != 0
                        if (!own || isFineRotation(awt)) continue
                        event.changes.fastForEach { it.consume() }
                        val px = (awt.preciseWheelRotation * WheelFeel.notchPx(lines[0], densityState.value)).toFloat()
                        val backlog = WheelFeel.MAX_BACKLOG_DP * densityState.value
                        if (awt.isShiftDown) glideX.add(px, backlog) else glideY.add(px, backlog)
                        target.at = event.changes.first().position
                        target.component = awt.component
                        target.x = awt.x
                        target.y = awt.y
                        target.modifiers = awt.modifiersEx
                        wake.trySend(Unit)
                    }
                }
            },
        ) { content() }
    }
}

private fun glideEvent(
    component: Component,
    target: WheelTarget,
    px: Float,
    horizontal: Boolean,
): GlideWheelEvent = GlideWheelEvent(component, System.currentTimeMillis(), target.modifiers, target.x, target.y, px, horizontal)

private const val LINES_POLL_MILLIS = 5_000L
private const val FIRST_FRAME_MILLIS = 16f
private const val NANOS_PER_MILLI = 1_000_000f

/** Switches for measuring: `BOUNDLESS_WHEEL=off` leaves the wheel to the framework, as before the glide. */
internal object WheelSwitches {
    val off: Boolean = System.getenv("BOUNDLESS_WHEEL").equals("off", ignoreCase = true)
}
