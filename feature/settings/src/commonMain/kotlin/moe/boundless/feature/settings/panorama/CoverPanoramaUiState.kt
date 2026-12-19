package moe.boundless.feature.settings.panorama

import moe.boundless.core.model.panorama.CoverPanoramaSettings
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed

/** Everything the Cover Panorama page shows. */
public data class CoverPanoramaUiState(
    val isLoaded: Boolean = false,
    val settings: CoverPanoramaSettings = CoverPanoramaSettings(),
) {
    /** The Look and Motion sections show while Panorama is on. */
    public val showsOptions: Boolean get() = settings.enabled

    /** The Speed section shows while the cover moves. */
    public val showsSpeed: Boolean get() = settings.enabled && settings.motion

    /** The words of the link row on Appearance, such as "Smooth look, moving, normal speed". */
    public val summary: String get() = summaryOf(settings)

    public companion object {
        public fun lookLabel(look: PanoramaLook): String =
            when (look) {
                PanoramaLook.Crisp -> "Crisp"
                PanoramaLook.Smooth -> "Smooth"
                PanoramaLook.Hazy -> "Hazy"
            }

        public fun speedLabel(speed: PanoramaSpeed): String =
            when (speed) {
                PanoramaSpeed.Slow -> "Slow"
                PanoramaSpeed.Normal -> "Normal"
                PanoramaSpeed.Fast -> "Fast"
            }

        public fun lookNote(look: PanoramaLook): String =
            when (look) {
                PanoramaLook.Crisp -> "Keeps the most detail. The cover stays easy to recognize."
                PanoramaLook.Smooth -> "Softened, with shapes still visible."
                PanoramaLook.Hazy -> "A heavy blur that reads as a wash of the cover's colors."
            }

        public fun summaryOf(settings: CoverPanoramaSettings): String =
            if (settings.motion) {
                "${lookLabel(settings.look)} look, moving, ${speedLabel(settings.speed).lowercase()} speed"
            } else {
                "${lookLabel(settings.look)} look, still"
            }
    }
}

/** What the reader can do on the Cover Panorama page. */
public sealed interface CoverPanoramaEvent {
    public data class SetEnabled(
        val on: Boolean,
    ) : CoverPanoramaEvent

    public data class SetLook(
        val look: PanoramaLook,
    ) : CoverPanoramaEvent

    public data class SetMotion(
        val on: Boolean,
    ) : CoverPanoramaEvent

    public data class SetSpeed(
        val speed: PanoramaSpeed,
    ) : CoverPanoramaEvent
}
