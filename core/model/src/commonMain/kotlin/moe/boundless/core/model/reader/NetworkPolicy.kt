package moe.boundless.core.model.reader

/** What kind of connection the device has, as far as the platform can tell. */
public enum class NetworkClass {
    Wifi,
    Ethernet,
    Cellular,
    Other,
    None,
}

/** [this] as it reads when the device is treated as online: no connection reads as an unknown one, which every gate allows. */
public fun NetworkClass.assuming(assumeOnline: Boolean): NetworkClass =
    if (assumeOnline &&
        this == NetworkClass.None
    ) {
        NetworkClass.Other
    } else {
        this
    }

/**
 * Whether a feature that fetches in the background may use the connection (the Flutter `NetworkPolicy.allows`). Only a known
 * cellular link blocks Wi-Fi Only: unknown, VPN only and offline all pass, so a reader on a VPN is never locked out. Synchronous
 * and pure, because a page turn must never wait on it.
 */
public object NetworkPolicy {
    /** Whether [gate] allows a background fetch on a [network] link. */
    public fun allows(
        gate: NetworkGate,
        network: NetworkClass,
    ): Boolean =
        when (gate) {
            NetworkGate.Always -> true
            NetworkGate.Never -> false
            NetworkGate.WifiOnly -> network != NetworkClass.Cellular
        }

    /** Wi-Fi and Ethernet are unmetered; every other link may be metered. */
    public fun isUnmeteredLike(network: NetworkClass): Boolean = network == NetworkClass.Wifi || network == NetworkClass.Ethernet
}
