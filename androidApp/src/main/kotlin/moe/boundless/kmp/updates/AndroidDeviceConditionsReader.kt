package moe.boundless.kmp.updates

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.PowerManager
import moe.boundless.core.model.library.DeviceConditions

/**
 * Reads Battery Saver and the active network from the framework and hands the facts to [ConditionsMapping]. Not JVM tested:
 * it holds no rule. ACCESS_NETWORK_STATE comes into the manifest from WorkManager's own.
 */
internal class AndroidDeviceConditionsReader(
    context: Context,
) {
    private val appContext = context.applicationContext

    /** The conditions now. A missing service reads as no power saving and no connection. */
    fun read(): DeviceConditions {
        val power = appContext.getSystemService(PowerManager::class.java)
        val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity?.activeNetwork?.let(connectivity::getNetworkCapabilities)
        return ConditionsMapping.of(
            powerSave = power?.isPowerSaveMode == true,
            hasInternet = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            cellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true,
            wifiOrEthernet =
                capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                    capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            notMetered = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true,
        )
    }
}
