package moe.boundless.desktop.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.core.model.reader.assuming
import moe.boundless.core.preferences.AssumeOnline
import moe.boundless.data.downloads.DownloadNetwork
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.NetworkInterface
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What the program knows of one network adapter of the PC. */
internal data class LinkInfo(
    val name: String,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isVirtual: Boolean,
    val hasAddress: Boolean,
)

/**
 * What kind of connection the PC has, for the Wi-Fi rule of Sync and the mobile data rules of Downloads. Windows does not tell a
 * program which adapter carries the traffic or whether a connection is metered, so the kind is read from the adapters that are up
 * and have an address. A wired link wins over Wi-Fi, which wins over a cellular modem, so a PC that has any other way out is never
 * held back for a SIM it is not using. An adapter with no known name is [NetworkClass.Other], which every rule allows.
 */
internal object LinkClassifier {
    private val VIRTUAL =
        Regex("virtual|vmware|hyper-v|vbox|loopback|\\btap\\b|tunnel|wintun|vpn|bluetooth|miniport|teredo|isatap", RegexOption.IGNORE_CASE)
    private val CELLULAR = Regex("cellular|mobile broadband|wwan|\\blte\\b|\\b5g\\b|gsm|umts", RegexOption.IGNORE_CASE)
    private val WIFI = Regex("wi-?fi|wireless|wlan|802\\.11", RegexOption.IGNORE_CASE)
    private val WIRED = Regex("ethernet|gbe|\\blan\\b|family controller|gigabit", RegexOption.IGNORE_CASE)

    /** The class of the best of [links], or [NetworkClass.None] when none is usable. */
    fun classify(links: List<LinkInfo>): NetworkClass {
        val usable = links.filter { it.isUp && !it.isLoopback && !it.isVirtual && it.hasAddress && !VIRTUAL.containsMatchIn(it.name) }
        if (usable.isEmpty()) return NetworkClass.None
        val kinds = usable.map { kindOf(it.name) }.toSet()
        return when {
            NetworkClass.Ethernet in kinds -> NetworkClass.Ethernet
            NetworkClass.Wifi in kinds -> NetworkClass.Wifi
            NetworkClass.Cellular in kinds && NetworkClass.Other !in kinds -> NetworkClass.Cellular
            else -> NetworkClass.Other
        }
    }

    private fun kindOf(name: String): NetworkClass =
        when {
            CELLULAR.containsMatchIn(name) -> NetworkClass.Cellular
            WIFI.containsMatchIn(name) -> NetworkClass.Wifi
            WIRED.containsMatchIn(name) -> NetworkClass.Ethernet
            else -> NetworkClass.Other
        }

    /** The adapters of this PC now. Blocking. */
    fun adapters(): List<LinkInfo> =
        try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().map { adapter ->
                LinkInfo(
                    name = adapter.displayName.orEmpty(),
                    isUp = adapter.isUp,
                    isLoopback = adapter.isLoopback,
                    isVirtual = adapter.isVirtual,
                    hasAddress = adapter.inetAddresses.toList().any { usable(it) },
                )
            }
        } catch (e: java.net.SocketException) {
            emptyList()
        }

    private fun usable(address: java.net.InetAddress): Boolean =
        !address.isLoopbackAddress && !address.isLinkLocalAddress && (address is Inet4Address || address is Inet6Address)
}

/** [DownloadNetwork] over the adapters of the PC. It polls only while the queue is held and asks for changes. */
internal class DesktopDownloadNetwork(
    private val adapters: () -> List<LinkInfo> = LinkClassifier::adapters,
    private val pollEvery: Duration = POLL,
) : DownloadNetwork {
    override suspend fun refresh(): NetworkClass = withContext(Dispatchers.IO) { LinkClassifier.classify(adapters()) }

    override val changes: Flow<NetworkClass> =
        flow {
            while (true) {
                emit(LinkClassifier.classify(adapters()))
                delay(pollEvery)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    private companion object {
        val POLL: Duration = 10.seconds
    }
}

/** The connection as the queue sees it while Treat This Device as Online is on: no connection reads as an unknown one. */
internal class AssumingOnlineDownloadNetwork(
    private val delegate: DownloadNetwork,
    private val assume: AssumeOnline,
) : DownloadNetwork {
    override suspend fun refresh(): NetworkClass = delegate.refresh().assuming(assume.enabled.value)

    override val changes: Flow<NetworkClass> =
        combine(delegate.changes, assume.enabled) { network, assumed -> network.assuming(assumed) }.distinctUntilChanged()
}
