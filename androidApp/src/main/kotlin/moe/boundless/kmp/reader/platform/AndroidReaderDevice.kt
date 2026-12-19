package moe.boundless.kmp.reader.platform

import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.PerformanceTier
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.data.upscale.UpscaleStatus
import moe.boundless.feature.reader.platform.PageUpscaling
import moe.boundless.feature.reader.platform.PageUpscalingFeed
import moe.boundless.feature.reader.platform.ReaderDevice

/**
 * The [ReaderDevice] of Android. The tier follows Battery Saver, so it is read each time; e-ink hardware can exist here; a rotation
 * lock means something; and Android is the one platform that can take the volume keys while a reader is in front.
 */
internal class AndroidReaderDevice(
    private val facts: () -> DeviceFacts,
    private val textureLimit: GlTextureLimit,
    private val upscaler: Lazy<UpscaleService>,
    private val scope: CoroutineScope,
) : ReaderDevice {
    override val tier: PerformanceTier get() = DeviceRules.tier(facts())
    override val isLargeWindow: Boolean get() = DeviceRules.isLargeWindow(facts())
    override val supportsEink: Boolean = true
    override val rotationLockIgnored: Boolean = false
    override val supportsVolumeKeys: Boolean = true

    override val supportsScrollReveal: Boolean = true
    override val supportsCutoutChoice: Boolean = true
    override val selectsWithPointer: Boolean = false
    override val supportsPageCurl: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    // The first read starts the probe and answers the floor, which only tiles a little more until the real number is known.
    override val maxTextureSide: Int get() = textureLimit.maxSide

    override val pageUpscaling: PageUpscaling get() =
        upscaler.value.status.value
            .toUpscaling()

    override val pageUpscalingFeed: PageUpscalingFeed =
        object : PageUpscalingFeed {
            override val changes: Flow<PageUpscaling> get() =
                upscaler.value.status
                    .map { it.toUpscaling() }
                    .distinctUntilChanged()
        }

    override fun checkPageUpscaling() {
        scope.launch { upscaler.value.ensureBenchmark() }
    }
}

/** Not offered where the model cannot run or the device is too slow; "checking" until the first measurement ends. */
internal fun UpscaleStatus.toUpscaling(): PageUpscaling {
    val measured = benchmark
    return when {
        !supported || broken || benchmarkFailed -> PageUpscaling.Unavailable
        measured == null -> PageUpscaling.Checking
        measured.fastEnoughForPages -> PageUpscaling.Ready
        else -> PageUpscaling.Unavailable
    }
}
