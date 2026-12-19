package moe.boundless.data.tracking

import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.security.SecureRandomBytes

/** The adapters, by tracker. [create] makes the eight the app uses; a test builds its own. */
public class TrackerRegistry(
    private val adapters: Map<TrackerId, TrackerAdapter>,
) {
    /** The adapter of [tracker]. Every tracker has one. */
    public fun of(tracker: TrackerId): TrackerAdapter = adapters.getValue(tracker)

    public companion object {
        /** The registry over [transport], naming the app as [userAgent] and drawing PKCE material from [random]. */
        public fun create(
            transport: HttpTransport,
            userAgent: String,
            random: SecureRandomBytes,
        ): TrackerRegistry =
            TrackerRegistry(
                listOf(
                    AniListTracker(transport, userAgent, random),
                    MalTracker(transport, userAgent, random),
                    KitsuTracker(transport, userAgent),
                    ShikimoriTracker(transport, userAgent, random),
                    BangumiTracker(transport, userAgent, random),
                    MangaUpdatesTracker(transport, userAgent),
                    MangaBakaTracker(transport, userAgent, random),
                    HardcoverTracker(transport, userAgent, random),
                ).associateBy { it.id },
            )
    }
}
