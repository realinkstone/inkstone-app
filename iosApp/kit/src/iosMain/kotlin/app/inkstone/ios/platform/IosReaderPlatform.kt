package app.inkstone.ios.platform

import app.inkstone.ios.IosImageLoader
import kotlinx.coroutines.CancellationException
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad

/**
 * What the iPhone or iPad tells the reader about itself. The tier follows Low Power Mode, so it is read each time; an iPad has the
 * large window and ignores the rotation lock; every Apple device bends a page as it turns. No e-ink and no volume keys here.
 */
internal class IosReaderDevice : ReaderDevice {
    private val pad: Boolean by lazy { UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad }

    override val tier: PerformanceTier
        get() {
            val info = NSProcessInfo.processInfo
            val short = info.physicalMemory < LIGHT_BELOW_BYTES
            return if (short || info.lowPowerModeEnabled) PerformanceTier.Light else PerformanceTier.Standard
        }

    override val isLargeWindow: Boolean get() = pad
    override val supportsEink: Boolean = false
    override val rotationLockIgnored: Boolean get() = pad
    override val supportsPageCurl: Boolean = true

    private companion object {
        // The same line as Android: a 3 GB phone reports a little under 3 GB and is Light, a 4 GB one is not.
        val LIGHT_BELOW_BYTES: ULong = 3200uL * 1024uL * 1024uL
    }
}

/**
 * Cache Ahead and the next chapter's lookahead: the page is fetched into the image loader's disk cache and not decoded, so a warm costs
 * no memory and the page opens from disk when the reader gets there.
 */
internal class IosPageWarmer(
    private val loader: IosImageLoader,
) : PageWarmer {
    override suspend fun warm(
        ref: ImageRef,
        targetWidthPx: Int,
    ): Outcome<Unit> =
        try {
            if (loader.bytes(ref) != null) Outcome.Success(Unit) else Outcome.Failure(AppError.Network("The page could not be fetched."))
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            Outcome.Failure(AppError.Network(e.message ?: "The page could not be fetched."))
        }
}
