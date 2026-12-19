package moe.boundless.data.sources.images

import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.tracing.TraceNames
import moe.boundless.core.tracing.Tracer
import moe.boundless.core.tracing.traced
import moe.boundless.data.sources.descramble.ImageDescrambler

/**
 * The [ImageDescrambleGateway] over the engine's [ImageDescrambler] (ADR 0011). The platform loader calls it for a
 * reference marked scrambled, so the work leaves the caller's thread for the default dispatcher and shows as an
 * `image.descramble` span. The descrambler's [Outcome] comes back unchanged.
 */
internal class DefaultImageDescrambleGateway(
    private val descrambler: ImageDescrambler,
    private val dispatchers: DispatcherProvider,
    private val tracer: Tracer,
) : ImageDescrambleGateway {
    override suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
    ): Outcome<ByteArray> =
        tracer.traced(TraceNames.IMAGE_DESCRAMBLE) {
            withContext(dispatchers.default) { descrambler.descramble(bytes, headers, recipe) }
        }
}
