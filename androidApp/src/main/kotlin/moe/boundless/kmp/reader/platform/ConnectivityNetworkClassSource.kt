package moe.boundless.kmp.reader.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.feature.reader.platform.NetworkClassSource

/** What the connectivity manager says about the default network, as plain values so the class mapping is a pure function. */
internal data class NetworkFacts(
    val connected: Boolean,
    val wifi: Boolean = false,
    val ethernet: Boolean = false,
    val cellular: Boolean = false,
)

/** The kind of connection a set of capabilities means. Only a known cellular link can block Wi-Fi Only, so anything odd is Other. */
internal object NetworkClassMapping {
    /** [NetworkClass.None] when offline, then Wi-Fi, Ethernet and cellular in that order, else Other (a VPN alone, Bluetooth). */
    fun of(facts: NetworkFacts): NetworkClass =
        when {
            !facts.connected -> NetworkClass.None
            facts.wifi -> NetworkClass.Wifi
            facts.ethernet -> NetworkClass.Ethernet
            facts.cellular -> NetworkClass.Cellular
            else -> NetworkClass.Other
        }

    /** The facts of [capabilities], or an offline answer for none. */
    fun factsOf(capabilities: NetworkCapabilities?): NetworkFacts =
        if (capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            NetworkFacts(connected = false)
        } else {
            NetworkFacts(
                connected = true,
                wifi = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                ethernet = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                cellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            )
        }
}

/**
 * [NetworkClassSource] over the connectivity manager. [changes] registers a default network callback while it is collected and
 * updates [current] on every change; [refresh] reads the active network once. A failing read leaves the class unknown, which every
 * gate allows.
 */
internal class ConnectivityNetworkClassSource(
    context: Context,
) : NetworkClassSource {
    private val manager = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    @Volatile
    override var current: NetworkClass = NetworkClass.Other
        private set

    override val changes: Flow<NetworkClass> =
        callbackFlow {
            val connectivity = manager
            if (connectivity == null) {
                close()
                return@callbackFlow
            }
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) {
                        trySend(NetworkClassMapping.of(NetworkClassMapping.factsOf(capabilities)))
                    }

                    override fun onLost(network: Network) {
                        trySend(NetworkClass.None)
                    }
                }
            try {
                connectivity.registerDefaultNetworkCallback(callback)
            } catch (denied: SecurityException) {
                // No ACCESS_NETWORK_STATE: the class stays unknown rather than ending the reader.
                close()
                return@callbackFlow
            }
            awaitClose { runCatching { connectivity.unregisterNetworkCallback(callback) } }
        }.distinctUntilChanged().onEach { current = it }

    override suspend fun refresh(): NetworkClass {
        val connectivity = manager ?: return NetworkClass.Other
        val read =
            try {
                val capabilities = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)
                NetworkClassMapping.of(NetworkClassMapping.factsOf(capabilities))
            } catch (denied: SecurityException) {
                NetworkClass.Other
            }
        current = read
        return read
    }
}
