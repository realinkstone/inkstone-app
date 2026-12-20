package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import moe.boundless.kmp.player.logic.MergedGroupId
import moe.boundless.kmp.player.logic.TrackNaming
import moe.boundless.kmp.player.model.AudioSource
import moe.boundless.kmp.player.model.MediaChoice

/**
 * The audio and subtitle tracks the stream carries, as lists the panel shows, and the selection of one. A choice's id is its place in
 * its list; the subtitle list opens with an Off row whose id is [OFF].
 */
@OptIn(UnstableApi::class)
internal class TrackCatalog private constructor(
    val audio: List<Entry>,
    val text: List<Entry>,
) {
    /** One track: the row, and where it lives in the player's track groups. */
    class Entry(
        val choice: MediaChoice,
        /** The group the track belongs to; null for the Off row, which owns none. */
        val group: Tracks.Group?,
        val trackIndex: Int,
        val selected: Boolean,
        /** What the stream (or the source, for a separate audio file) says the language is, or null. */
        val language: String? = null,
        /** What the stream or the source calls the track, or null. */
        val label: String? = null,
        /** A forced track: it translates signs and foreign speech only and shows no dialogue of its own. */
        val forced: Boolean = false,
    )

    /** The id of the selected audio row, or -1 when none is. */
    val audioSelected: Int get() = audio.firstOrNull { it.selected }?.choice?.id ?: -1

    /** The id of the selected subtitle row: [OFF] when none is on. */
    val textSelected: Int get() = text.firstOrNull { it.selected }?.choice?.id ?: OFF

    /**
     * The full subtitle track to switch to when the player turned on a forced one by itself: the selected track is forced, the audio is in
     * another language than it, and a track with the dialogue exists in its language. Null when nothing should change. Signs over a dub in
     * the same language are what a forced track is for.
     */
    fun strayForcedFix(): Entry? {
        val picked = text.firstOrNull { it.selected && it.forced } ?: return null
        val pickedLanguage = primaryLanguage(picked.language) ?: return null
        val audioLanguage = primaryLanguage(audio.firstOrNull { it.selected }?.language)
        if (audioLanguage != null && audioLanguage == pickedLanguage) return null
        return text.firstOrNull { it.group != null && !it.forced && primaryLanguage(it.language) == pickedLanguage }
    }

    private fun primaryLanguage(tag: String?): String? =
        tag
            ?.takeIf {
                it.isNotBlank()
            }?.substringBefore('-')
            ?.substringBefore('_')
            ?.lowercase()

    /** Selects audio row [id]. */
    fun selectAudio(
        player: Player,
        id: Int,
    ) {
        val entry = audio.firstOrNull { it.choice.id == id } ?: return
        apply(player, C.TRACK_TYPE_AUDIO, entry)
    }

    /** Selects subtitle row [id], or turns subtitles off for [OFF]. */
    fun selectText(
        player: Player,
        id: Int,
    ) {
        apply(player, C.TRACK_TYPE_TEXT, text.firstOrNull { it.choice.id == id })
    }

    private fun apply(
        player: Player,
        type: Int,
        entry: Entry?,
    ) {
        val builder = player.trackSelectionParameters.buildUpon()
        val group = entry?.group
        if (entry == null || group == null) {
            builder.setTrackTypeDisabled(type, true)
        } else {
            builder.setTrackTypeDisabled(type, false)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, entry.trackIndex))
        }
        player.trackSelectionParameters = builder.build()
    }

    companion object {
        /** The id of the Off row of the subtitle list. */
        const val OFF = -1

        fun of(
            tracks: Tracks,
            fallbackName: (Int) -> String,
            offName: String,
            signsOnly: String,
            externalAudio: List<AudioSource> = emptyList(),
        ): TrackCatalog {
            val audio = entries(tracks, C.TRACK_TYPE_AUDIO, fallbackName, withChannels = true, externalAudio, signsOnly)
            val text = ordered(entries(tracks, C.TRACK_TYPE_TEXT, fallbackName, withChannels = false, emptyList(), signsOnly))
            val textSelected = text.any { it.selected }
            val off = Entry(MediaChoice(OFF, offName, isOff = true), group = null, trackIndex = 0, selected = !textSelected)
            return TrackCatalog(audio, listOf(off) + text)
        }

        /** The tracks with the dialogue first and the forced ones (signs only) last, numbered again in that order. */
        private fun ordered(entries: List<Entry>): List<Entry> {
            val sorted = entries.filter { !it.forced } + entries.filter { it.forced }
            return sorted.mapIndexed { index, entry ->
                Entry(
                    MediaChoice(id = index, title = entry.choice.title),
                    entry.group,
                    entry.trackIndex,
                    entry.selected,
                    entry.language,
                    entry.label,
                    entry.forced,
                )
            }
        }

        private fun entries(
            tracks: Tracks,
            type: Int,
            fallbackName: (Int) -> String,
            withChannels: Boolean,
            external: List<AudioSource>,
            signsOnly: String,
        ): List<Entry> {
            val out = mutableListOf<Entry>()
            for (group in tracks.groups) {
                if (group.type != type) continue
                for (i in 0 until group.length) {
                    if (!group.isTrackSupported(i)) continue
                    val format = group.getTrackFormat(i)
                    // A separate audio file has no name of its own; the source's label and language name it.
                    val named = MergedGroupId.externalAudioIndex(group.mediaTrackGroup.id, external.size)?.let { external[it] }
                    val label = named?.label?.ifBlank { null } ?: format.label
                    val language = named?.language?.ifBlank { null } ?: format.language
                    val forced =
                        type == C.TRACK_TYPE_TEXT &&
                            (
                                (format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0 ||
                                    label?.contains("forced", ignoreCase = true) == true
                            )
                    val base =
                        TrackNaming.title(
                            label = label,
                            language = language,
                            channels = if (withChannels) format.channelCount else 0,
                            index = out.size,
                            fallback = fallbackName,
                        )
                    // A forced track says so, so a row that shows only signs is not taken for the full subtitles of its language.
                    val title = if (forced && !base.contains(signsOnly, ignoreCase = true)) "$base · $signsOnly" else base
                    out += Entry(MediaChoice(id = out.size, title = title), group, i, group.isTrackSelected(i), language, label, forced)
                }
            }
            return out
        }
    }
}
