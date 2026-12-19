package moe.boundless.kmp.ui.images

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.images.ImageRef
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.data.upscale.UpscaleKind
import moe.boundless.data.upscale.UpscaleService
import org.koin.mp.KoinPlatform

/** What a cover needs to ask for its sharper copy: the service, and whether the reader turned Upscale Covers on. */
@Immutable
internal class UpscaleCoversHost(
    val service: UpscaleService,
    val enabled: Boolean,
)

/** Null where no upscaler is provided (a preview, a test), which leaves every cover as it is. */
internal val LocalUpscaleCovers = compositionLocalOf<UpscaleCoversHost?> { null }

/** Provides [LocalUpscaleCovers] from the app's graph, following the Upscale Covers setting. */
@Composable
internal fun UpscaleCoversProvider(content: @Composable () -> Unit) {
    val koin = remember { KoinPlatform.getKoin() }
    val service = remember(koin) { koin.getOrNull<UpscaleService>() }
    val preferences = remember(koin) { koin.getOrNull<LibraryPreferences>() }
    val flow = remember(preferences) { preferences?.settings?.map { it.upscaleCovers }?.distinctUntilChanged() }
    val wanted by (flow ?: remember { kotlinx.coroutines.flow.flowOf(false) }).collectAsStateWithLifecycle(initialValue = false)
    val host = remember(service, wanted) { service?.takeIf { wanted }?.let { UpscaleCoversHost(it, enabled = true) } }
    CompositionLocalProvider(LocalUpscaleCovers provides host, content = content)
}

/**
 * The sharper copy of the cover [ref], shown at [size], or null while there is none: Upscale Covers is off, the cover is sharp enough, the
 * upscaler has not finished it, or it failed. A copy that is on disk answers in the first frame. The request is let go when the cover
 * leaves the screen, so a queued cover nobody sees is never made.
 */
@Composable
internal fun rememberSharperCover(
    ref: ImageRef?,
    size: IntSize,
): ImageRef? {
    val host = LocalUpscaleCovers.current ?: return null
    if (ref == null || !host.enabled || size.width <= 0 || size.height <= 0) return null
    val owner = remember { Any() }
    val found by produceState(initialValue = host.service.lookup(ref.url), ref.url) {
        if (value == null) value = host.service.request(ref, UpscaleKind.Cover, size.width, size.height, owner)
        awaitDispose { host.service.release(ref.url, owner) }
    }
    return found?.let { ImageRef(url = FILE_PREFIX + it) }
}

private const val FILE_PREFIX = "file://"
