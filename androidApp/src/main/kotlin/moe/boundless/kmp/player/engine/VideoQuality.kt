package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import moe.boundless.kmp.player.logic.Rendition
import moe.boundless.kmp.player.logic.RenditionPick

/**
 * The video renditions a stream carries, and the pick on them. A pick plays exactly one rendition (a track override) instead of a cap
 * that adaptive streaming follows when it likes; Auto lifts it. The tracks of the player list every rendition whatever is selected,
 * so the Quality rows come from them whole.
 */
@OptIn(UnstableApi::class)
internal object VideoQuality {
    /** A video track and where it lives. */
    private class Track(
        val group: Tracks.Group,
        val index: Int,
    )

    private fun video(tracks: Tracks): List<Track> =
        tracks.groups
            .filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { group -> (0 until group.length).map { Track(group, it) } }

    /** Every video track of [tracks] as a rendition; a size or bitrate the format lacks is 0. */
    fun renditions(tracks: Tracks): List<Rendition> = video(tracks).map(::rendition)

    private fun rendition(track: Track): Rendition {
        val format = track.group.getTrackFormat(track.index)
        return Rendition(
            width = format.width.coerceAtLeast(0),
            height = format.height.coerceAtLeast(0),
            bitrate = format.bitrate.coerceAtLeast(0),
            supported = track.group.isTrackSupported(track.index),
        )
    }

    /**
     * Puts the pick on the player: the caps at [maxHeight] and [maxBitrate] (0 for none), which hold the first rendition of a stream
     * under the pick before its tracks are known, and, once [tracks] lists the renditions, the override that forces the one the pick
     * lands on. Both 0 is Auto: no caps and no override. Below every rendition the caps still leave the lowest playing. Nothing is set
     * when the player already has exactly this, so the track change the override itself causes does not set it again.
     */
    fun apply(
        player: Player,
        maxHeight: Int,
        maxBitrate: Int,
        tracks: Tracks = Tracks.EMPTY,
    ) {
        val current = player.trackSelectionParameters
        val builder = current.buildUpon()
        if (maxHeight > 0) builder.setMaxVideoSize(Int.MAX_VALUE, maxHeight) else builder.clearVideoSizeConstraints()
        builder.setMaxVideoBitrate(if (maxBitrate > 0) maxBitrate else Int.MAX_VALUE)
        val list = video(tracks)
        val pick = RenditionPick.indexFor(list.map(::rendition), maxHeight, maxBitrate)
        if (pick == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        } else {
            val track = list[pick]
            builder.setOverrideForType(TrackSelectionOverride(track.group.mediaTrackGroup, track.index))
        }
        val next = builder.build()
        if (next != current) player.trackSelectionParameters = next
    }
}
