package app.inkstone.ios.platform

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.NetworkKind
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.assuming
import moe.boundless.core.preferences.AssumeOnline
import moe.boundless.data.downloads.DownloadNetwork
import moe.boundless.feature.reader.platform.NetworkClassSource
import platform.Foundation.NSProcessInfo
import platform.Foundation.lowPowerModeEnabled
import platform.Network.nw_interface_type_cellular
import platform.Network.nw_interface_type_wifi
import platform.Network.nw_interface_type_wired
import platform.Network.nw_path_get_status
import platform.Network.nw_path_is_constrained
import platform.Network.nw_path_is_expensive
import platform.Network.nw_path_monitor_create
import platform.Network.nw_path_monitor_set_queue
import platform.Network.nw_path_monitor_set_update_handler
import platform.Network.nw_path_monitor_start
import platform.Network.nw_path_status_satisfied
import platform.Network.nw_path_t
import platform.Network.nw_path_uses_interface_type
import platform.darwin.dispatch_queue_create
import kotlin.time.Duration.Companion.seconds

/** One reading of the link: whether it carries traffic, over what, and whether it costs (cellular, a hotspot) or is in Low Data Mode. */
internal data class IosLink(
    val satisfied: Boolean,
    val wifi: Boolean,
    val wired: Boolean,
    val cellular: Boolean,
    val expensive: Boolean,
    val constrained: Boolean,
) {
    /** The class the download gates and the reader read. */
    val networkClass: NetworkClass
        get() =
            when {
                !satisfied -> NetworkClass.None
                wifi -> NetworkClass.Wifi
                wired -> NetworkClass.Ethernet
                cellular -> NetworkClass.Cellular
                else -> NetworkClass.Other
            }
}

/** The one path monitor of the process: every gate that asks about the link reads it from here. */
internal object IosLinkMonitor {
    private val mutable = MutableStateFlow<IosLink?>(null)
    private var started = false

    /** The last reading, or null before the system has answered once. */
    val link: StateFlow<IosLink?> get() = mutable.asStateFlow()

    fun start() {
        if (started) return
        started = true
        val monitor = nw_path_monitor_create()
        nw_path_monitor_set_update_handler(monitor) { path -> mutable.value = read(path) }
        nw_path_monitor_set_queue(monitor, dispatch_queue_create("app.inkstone.network", null))
        nw_path_monitor_start(monitor)
    }

    /** The link now, waiting a moment for the first answer after launch. Unknown reads as a link of no known kind. */
    suspend fun current(): IosLink? {
        start()
        return mutable.value ?: withTimeoutOrNull(FIRST_READ_WAIT) { mutable.filterNotNull().first() }
    }

    private fun read(path: nw_path_t): IosLink =
        IosLink(
            satisfied = nw_path_get_status(path) == nw_path_status_satisfied,
            wifi = nw_path_uses_interface_type(path, nw_interface_type_wifi),
            wired = nw_path_uses_interface_type(path, nw_interface_type_wired),
            cellular = nw_path_uses_interface_type(path, nw_interface_type_cellular),
            expensive = nw_path_is_expensive(path),
            constrained = nw_path_is_constrained(path),
        )

    private val FIRST_READ_WAIT = 1.seconds
}

/** The download queue's view of the link, for Only on Wi-Fi. While Treat This Device as Online is on, no link reads as an unknown one. */
internal class IosDownloadNetwork(
    private val assume: AssumeOnline,
) : DownloadNetwork {
    override suspend fun refresh(): NetworkClass =
        (IosLinkMonitor.current()?.networkClass ?: NetworkClass.Other).assuming(assume.enabled.value)

    override val changes: Flow<NetworkClass> =
        combine(IosLinkMonitor.link.filterNotNull().map { it.networkClass }, assume.enabled) { network, assumed ->
            network.assuming(assumed)
        }.distinctUntilChanged()
}

/** The reader's view of the link (Cache Ahead, the data saver rules). The shared wrapper adds Treat This Device as Online. */
internal class IosNetworkClassSource : NetworkClassSource {
    override val current: NetworkClass get() = IosLinkMonitor.link.value?.networkClass ?: NetworkClass.Other

    override val changes: Flow<NetworkClass> =
        IosLinkMonitor.link
            .filterNotNull()
            .map { it.networkClass }
            .distinctUntilChanged()

    override suspend fun refresh(): NetworkClass = IosLinkMonitor.current()?.networkClass ?: NetworkClass.Other
}

/**
 * What the library check asks before it starts: Low Power Mode, and the link. A link of no known kind counts as Wi-Fi, as on Android,
 * and a link that costs (cellular, a hotspot) or is in Low Data Mode counts as metered.
 */
internal object IosDeviceConditions {
    suspend fun read(): DeviceConditions {
        val link = IosLinkMonitor.current()
        val network =
            when {
                link == null -> NetworkKind.Wifi
                !link.satisfied -> NetworkKind.None
                link.wifi || link.wired -> NetworkKind.Wifi
                link.cellular -> NetworkKind.Cellular
                else -> NetworkKind.Wifi
            }
        return DeviceConditions(
            powerSaving = NSProcessInfo.processInfo.lowPowerModeEnabled,
            network = network,
            metered = link != null && (link.expensive || link.constrained),
        )
    }
}
