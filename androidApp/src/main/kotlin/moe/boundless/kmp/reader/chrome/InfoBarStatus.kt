package moe.boundless.kmp.reader.chrome

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import moe.boundless.feature.reader.rules.BatteryReading
import java.util.Date

/** The clock text and the battery the information bar shows now. */
@Immutable
internal data class InfoBarStatus(
    val time: String = "",
    val battery: BatteryReading? = null,
)

/**
 * Keeps the bar's clock and battery current while the bar is on screen and the app is in front (ported from `_ReaderInfoBarState`).
 * The clock follows the minute boundary and the system's 12 or 24 hour choice; the battery is read when the bar appears, when the
 * app comes back, on a plug or unplug, and every minute, on the I/O dispatcher. The effect lives only as long as the bar is composed,
 * so a hidden bar keeps no timer and no listener.
 */
@Composable
internal fun rememberInfoBarStatus(
    showClock: Boolean,
    showBattery: Boolean,
    deps: ChromeDeps,
): State<InfoBarStatus> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val status = remember { mutableStateOf(InfoBarStatus()) }
    LaunchedEffect(showClock, showBattery, lifecycle) {
        val gate = Mutex()
        val reader = deps.battery.takeIf { showBattery }
        val format = DateFormat.getTimeFormat(context)

        // One read at a time: the probe behind the reader is not safe to share, and a retry must not overlap the minute's read.
        suspend fun refreshBattery() {
            if (reader == null) return
            gate.withLock {
                while (true) {
                    val reading = withContext(deps.dispatchers.io) { reader.read() }
                    val step = BatteryRules.after(status.value.battery, reading, reader.unavailable)
                    if (step.value != status.value.battery) status.value = status.value.copy(battery = step.value)
                    if (!step.retrySoon) break
                    delay(BatteryRules.RETRY_MILLIS)
                }
            }
        }
        if (reader == null && status.value.battery != null) status.value = status.value.copy(battery = null)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (reader != null) {
                launch { refreshBattery() }
                launch { reader.changes.collect { refreshBattery() } }
            }
            while (true) {
                val now = System.currentTimeMillis()
                if (showClock) status.value = status.value.copy(time = format.format(Date(now)))
                delay(ClockTick.delayMillis(now))
                if (reader != null) launch { refreshBattery() }
            }
        }
    }
    return status
}
