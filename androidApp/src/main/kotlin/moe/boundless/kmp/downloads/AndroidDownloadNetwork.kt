package moe.boundless.kmp.downloads

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import moe.boundless.core.model.reader.NetworkClass
import moe.boundless.data.downloads.DownloadNetwork

/** What kind of link the device is on, for the cellular and Wi-Fi gates of the download queue. */
internal class AndroidDownloadNetwork(
    context: Context,
) : DownloadNetwork {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override suspend fun refresh(): NetworkClass = classify(connectivity?.activeNetwork?.let(connectivity::getNetworkCapabilities))

    override val changes: Flow<NetworkClass> =
        callbackFlow {
            val manager = connectivity
            if (manager == null) {
                close()
                return@callbackFlow
            }
            val callback =
                object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(
                        network: Network,
                        capabilities: NetworkCapabilities,
                    ) {
                        trySend(classify(capabilities))
                    }

                    override fun onLost(network: Network) {
                        trySend(NetworkClass.None)
                    }
                }
            manager.registerDefaultNetworkCallback(callback)
            awaitClose { manager.unregisterNetworkCallback(callback) }
        }.distinctUntilChanged()

    internal companion object {
        /** The class of a link: Wi-Fi, Ethernet, cellular, or Other for anything else (a VPN only, Bluetooth), None with no internet. */
        fun classify(capabilities: NetworkCapabilities?): NetworkClass =
            when {
                capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> NetworkClass.None
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkClass.Wifi
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkClass.Ethernet
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkClass.Cellular
                else -> NetworkClass.Other
            }
    }
}
