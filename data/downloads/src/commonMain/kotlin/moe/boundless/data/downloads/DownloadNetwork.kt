package moe.boundless.data.downloads

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import moe.boundless.core.model.reader.NetworkClass

/** What kind of connection the device has, for the cellular and Wi-Fi gates of the download queue. */
public interface DownloadNetwork {
    /** Reads the connection now. A probe that fails reads as [NetworkClass.Other], which every gate allows. */
    public suspend fun refresh(): NetworkClass

    /** Emits whenever the class changes, so a queue held for Wi-Fi starts when Wi-Fi comes back. */
    public val changes: Flow<NetworkClass>
}

/**
 * The class the download queue reads from what a platform pushed: [base] as it came, or [NetworkClass.None] while the path carries no
 * traffic at all ([reachable] false), so a chapter that fails offline waits for the link and spends no retry. Treat This Device as
 * Online ([assumeOnline]) leaves [base] as it came.
 */
public fun downloadNetworkClass(
    base: NetworkClass,
    reachable: Boolean,
    assumeOnline: Boolean,
): NetworkClass = if (!reachable && !assumeOnline) NetworkClass.None else base

/** A connection nobody can tell the class of: every gate allows it. The default until a platform binds its own. */
public object UnknownDownloadNetwork : DownloadNetwork {
    override suspend fun refresh(): NetworkClass = NetworkClass.Other

    override val changes: Flow<NetworkClass> = emptyFlow()
}
