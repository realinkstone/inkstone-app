package moe.boundless.kmp.reader.wiring

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import coil3.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import moe.boundless.core.preferences.reader.ReaderPreferences
import moe.boundless.kmp.reader.platform.ReaderLoaders
import moe.boundless.kmp.reader.platform.ReaderWindowSize
import org.koin.mp.KoinPlatform

/**
 * The reader's own image loader for as long as the route is in the composition (design 6.3): the lease is taken once the setting
 * that sizes its cache is read, which is a few milliseconds after the route enters, and given back in the dispose, so the memory
 * half of the cache is released when the reader goes. Null until then; the comic body waits for it.
 */
@Composable
internal fun rememberReaderLoader(): ImageLoader? {
    val keeper = remember { ReaderLeaseKeeper(KoinPlatform.getKoin().get<ReaderLoaders>()) }
    val size = LocalWindowInfo.current.containerSize
    var loader by remember { mutableStateOf<ImageLoader?>(null) }
    LaunchedEffect(keeper) {
        val sharper = sharperPages(KoinPlatform.getKoin().get())
        loader = keeper.acquire(ReaderWindowSize(size.width, size.height), sharper)
    }
    DisposableEffect(keeper) { onDispose { keeper.release() } }
    return loader
}

private const val TAG = "ReaderLoader"

/** The Sharper Pages setting now. A store that cannot be read counts as off: the default budget is the safe one. */
private suspend fun sharperPages(preferences: ReaderPreferences): Boolean =
    try {
        preferences.settings
            .first()
            .comics.sharperPages
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (
        @Suppress("TooGenericExceptionCaught") failure: Exception,
    ) {
        Log.w(TAG, "The Sharper Pages setting could not be read.", failure)
        false
    }
