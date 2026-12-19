package moe.boundless.kmp.navigation

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** Whether the animator duration scale means the reader asked for no motion: Android's way of saying Reduce Motion is a scale of 0. */
internal fun isMotionReduced(animatorDurationScale: Float): Boolean = animatorDurationScale == 0f

private fun readMotionReduced(context: Context): Boolean =
    isMotionReduced(Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f))

/** Whether animations are turned off in the system settings, kept current while the shell is composed. */
@Composable
internal fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    var reduced by remember { mutableStateOf(readMotionReduced(context)) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    reduced = readMotionReduced(context)
                }
            }
        val resolver = context.contentResolver
        resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return reduced
}
