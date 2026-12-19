package moe.boundless.kmp.updates

import moe.boundless.core.model.library.DeviceConditions
import moe.boundless.core.model.library.NetworkKind

/** The mapping of what the framework reports to the shared [DeviceConditions], kept apart so it is tested without a device. */
internal object ConditionsMapping {
    /**
     * Wi-Fi and ethernet are [NetworkKind.Wifi]. A connection on any other transport (a VPN, Bluetooth tethering) counts as
     * Wi-Fi too, because the Flutter policy only blocked a link it knew to be cellular. Without the internet capability there
     * is no connection. A connection is metered when it lacks the not metered capability.
     */
    fun of(
        powerSave: Boolean,
        hasInternet: Boolean,
        cellular: Boolean,
        wifiOrEthernet: Boolean,
        notMetered: Boolean,
    ): DeviceConditions {
        val network =
            when {
                !hasInternet -> NetworkKind.None
                wifiOrEthernet -> NetworkKind.Wifi
                cellular -> NetworkKind.Cellular
                else -> NetworkKind.Wifi
            }
        return DeviceConditions(powerSaving = powerSave, network = network, metered = !notMetered)
    }
}
