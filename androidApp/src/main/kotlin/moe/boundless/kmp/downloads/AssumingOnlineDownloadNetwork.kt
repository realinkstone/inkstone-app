package moe.boundless.kmp.downloads

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.assuming
import moe.boundless.core.preferences.AssumeOnline
import moe.boundless.data.downloads.DownloadNetwork

/** The download queue's view of the connection while Treat This Device as Online is on: no connection reads as an unknown one. */
internal class AssumingOnlineDownloadNetwork(
    private val delegate: DownloadNetwork,
    private val assume: AssumeOnline,
) : DownloadNetwork {
    override suspend fun refresh(): NetworkClass = delegate.refresh().assuming(assume.enabled.value)

    override val changes: Flow<NetworkClass> =
        combine(delegate.changes, assume.enabled) { network, assumed -> network.assuming(assumed) }.distinctUntilChanged()
}
