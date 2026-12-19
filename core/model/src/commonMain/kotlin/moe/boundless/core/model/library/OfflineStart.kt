package moe.boundless.core.model.library

import moe.boundless.core.model.reader.NetworkClass

/** When the Library and History start on what is downloaded (the Flutter `shouldPreselectDownloaded`). */
public object OfflineStart {
    /**
     * Whether to start on Downloaded: once per launch, only when the switch is on, the filter row is shown, the reader has not picked
     * anything yet, a visible title is downloaded and the device has no connection at all. A VPN that makes the device look offline
     * is answered by the switch, and by Treat This Device as Online, which reads as an unknown connection.
     */
    public fun shouldPreselectDownloaded(
        enabled: Boolean,
        chipsShown: Boolean,
        alreadyPicked: Boolean,
        anyDownloaded: Boolean,
        network: NetworkClass,
    ): Boolean = enabled && chipsShown && !alreadyPicked && anyDownloaded && network == NetworkClass.None
}
