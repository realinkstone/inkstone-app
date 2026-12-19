package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.data.downloads.DownloadNetwork

/** A [DownloadNetwork] a test steers: the link it reports now. */
public class FakeDownloadNetwork(
    initial: NetworkClass = NetworkClass.Wifi,
) : DownloadNetwork {
    private val link = MutableStateFlow(initial)

    public var current: NetworkClass
        get() = link.value
        set(value) {
            link.value = value
        }

    override suspend fun refresh(): NetworkClass = link.value

    override val changes: Flow<NetworkClass> = link
}
