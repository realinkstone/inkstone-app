package moe.boundless.kmp.reader.chrome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.feature.reader.platform.ReaderDevice
import moe.boundless.kmp.reader.platform.BatteryReader
import org.koin.mp.KoinPlatform

/**
 * What the chrome asks the app's graph for, resolved once per screen: the device (which buttons make sense, whether e-ink is
 * there), the battery reader of the information bar and the dispatchers the battery is read on. The leaf signatures of design 17.8
 * carry no such parameter, so the chrome looks them up the way the comic body does.
 */
@Stable
internal class ChromeDeps(
    val device: ReaderDevice,
    val battery: BatteryReader?,
    val dispatchers: DispatcherProvider,
)

/** The chrome's [ChromeDeps], resolved when the screen enters the composition. */
@Composable
internal fun rememberChromeDeps(): ChromeDeps =
    remember {
        val koin = KoinPlatform.getKoin()
        ChromeDeps(device = koin.get(), battery = koin.getOrNull(), dispatchers = koin.get())
    }
