package moe.boundless.feature.reader.platform

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.assuming
import moe.boundless.core.preferences.AssumeOnline

/**
 * A [NetworkClassSource] that reads no connection as an unknown one while Treat This Device as Online is on (the Flutter
 * `NetworkPolicy` with `assumeOnline`), for a device that wrongly thinks it is offline. Everything else passes through.
 */
public class AssumingOnlineNetworkClassSource(
    private val delegate: NetworkClassSource,
    private val assume: AssumeOnline,
) : NetworkClassSource {
    override val current: NetworkClass get() = delegate.current.assuming(assume.enabled.value)

    override val changes: Flow<NetworkClass> =
        combine(delegate.changes, assume.enabled) { network, assumed -> network.assuming(assumed) }.distinctUntilChanged()

    override suspend fun refresh(): NetworkClass = delegate.refresh().assuming(assume.enabled.value)
}
