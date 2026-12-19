package moe.boundless.kmp.reader.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.SingletonImageLoader

/** The loader of the reader that is open, provided by its route from its [ReaderLoaderLease]. Null outside a reader. */
internal val LocalReaderImageLoader: ProvidableCompositionLocal<ImageLoader?> = staticCompositionLocalOf { null }

/** The reader's loader, or the app's own when none is provided (a preview, a test), so a page picture is never without one. */
@Composable
internal fun readerImageLoader(): ImageLoader = LocalReaderImageLoader.current ?: SingletonImageLoader.get(LocalContext.current)
