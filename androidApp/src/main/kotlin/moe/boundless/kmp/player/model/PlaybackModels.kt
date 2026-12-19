package moe.boundless.kmp.player.model

import moe.boundless.core.model.VideoStream

/** What a stretch of an episode is, as a source describes it. [Jump] is no stretch: with no opening marked, a plain jump ahead. */
internal enum class SkipKind { Intro, Outro, Recap, Jump }

/** A stretch of an episode a viewer can skip: the opening, the ending or a recap, in seconds from the start. */
internal data class SkipRange(
    val kind: SkipKind,
    val start: Double,
    val end: Double,
) {
    /** Whether [time] is inside, leaving the last half second out so the pill goes before the jump would land on the end. */
    fun contains(time: Double): Boolean = time >= start && time < end - END_MARGIN

    private companion object {
        const val END_MARGIN = 0.5
    }
}

/** A subtitle file a stream comes with, or the viewer added. [url] is an http address or a content address. */
internal data class SubtitleSource(
    val label: String,
    val language: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** The media type when it is known better than the address says (a picked file); else read from the address. */
    val mimeType: String? = null,
    /** How far the source says the file is off the video, in milliseconds: positive shows every cue later. 0 shows the file as it is. */
    val offsetMs: Int = 0,
)

/** A separate audio file that plays with the video (a dub, a commentary), for a stream whose own audio is another language. */
internal data class AudioSource(
    val label: String,
    val language: String,
    val url: String,
)

/** One way to watch the episode: a server and quality the source lists. */
internal data class StreamOption(
    val label: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleSource> = emptyList(),
    val skips: List<SkipRange> = emptyList(),
    val audio: List<AudioSource> = emptyList(),
    /** The media type the source names for the stream, or null to let the address decide. */
    val mimeType: String? = null,
    /** The server the source got the stream from (`VixSrc`, `Rumble`), trimmed, or null when it does not say. [label] is its quality. */
    val server: String? = null,
    /** The pending stream this option stands for: [url] is a player page to open first, never a media address. Null for a stream. */
    val embed: VideoStream? = null,
    /** The stream's AES-128 key as 32 hex characters, when the source sends it (`VideoStream.hlsKey`). */
    val hlsKey: String? = null,
) {
    /** True for a player page that must be opened (with a hidden web view) before there is anything to play. */
    val isPending: Boolean get() = embed != null
}

/** One thing to play: the stream, the headers a source needs for it, and what the controls say about it. */
internal data class PlaybackItem(
    val id: String,
    val url: String,
    val title: String,
    val headers: Map<String, String> = emptyMap(),
    val subtitle: String? = null,
    val artwork: String? = null,
    val skips: List<SkipRange> = emptyList(),
    /** Where to start, in seconds, when the viewer has watched part of it. */
    val resumeAt: Double = 0.0,
    val subtitles: List<SubtitleSource> = emptyList(),
    /** Every stream the source offered. Empty for a local file and a saved copy. */
    val options: List<StreamOption> = emptyList(),
    val optionIndex: Int = 0,
    /** Separate audio files that play with the video. */
    val audioFiles: List<AudioSource> = emptyList(),
    /** The key of the saved copy this item plays from the download cache, or null when it plays from [url]. */
    val offlineKey: String? = null,
    /** The media type of [url] when the resolver knows it better than the address does (a picked file). */
    val mimeType: String? = null,
    /** Subtitle files the viewer added to this item with the file picker. */
    val addedSubtitles: List<SubtitleSource> = emptyList(),
    /** What the media notification calls the episode: its clean name, else "Episode 5". Null falls back to [title]. */
    val episodeTitle: String? = null,
    /** The AES-128 key of the stream playing, as 32 hex characters, when the source sends it. */
    val hlsKey: String? = null,
) {
    /** The title of the media notification and the Cast screen: the episode's clean name, else the title. */
    val notificationTitle: String get() = episodeTitle?.takeIf { it.isNotBlank() } ?: title

    /** What sits under it: the series when the episode has a name of its own, else the line the controls show. */
    val notificationArtist: String? get() = if (!episodeTitle.isNullOrBlank()) title else subtitle

    /** Whether the stream is on this device: a local file or a saved copy. */
    val isLocal: Boolean get() = offlineKey != null || url.startsWith("content:") || url.startsWith("file:")

    /** Every subtitle file to offer: the ones the stream came with, then the ones added. */
    val allSubtitles: List<SubtitleSource> get() = subtitles + addedSubtitles

    /** True when the option this item stands on is a player page, not a stream the player can be handed. */
    val onPendingOption: Boolean get() = options.getOrNull(optionIndex)?.isPending == true

    /** This item playing option [index] instead, keeping the title, the added files and the resume position. */
    fun applying(
        index: Int,
        resumeAt: Double,
    ): PlaybackItem {
        val option = options.getOrNull(index) ?: return this
        return copy(
            url = option.url,
            headers = option.headers,
            skips = option.skips,
            resumeAt = resumeAt,
            subtitles = option.subtitles,
            audioFiles = option.audio,
            mimeType = option.mimeType,
            hlsKey = option.hlsKey,
            optionIndex = index,
        )
    }

    /** This item with a subtitle file the viewer added. */
    fun withSubtitle(source: SubtitleSource): PlaybackItem = copy(addedSubtitles = addedSubtitles + source)
}

/**
 * A row of the episode list. [number] is the episode's number as written ("5", or "" when it has none) and [title] its own name
 * without an "Episode 5" prefix ("" when it has none), so a row can say the number once.
 */
internal data class EpisodeEntry(
    val id: String,
    val number: String,
    val title: String,
    /** 0 to 1: how much of it has been watched. */
    val watched: Float = 0f,
    val downloaded: Boolean = false,
    /** The season it belongs to ([moe.boundless.kmp.player.logic.SeasonEntry.id]), or null in a flat list. */
    val seasonId: String? = null,
    /** A picture of the episode, or null: the row then has no picture slot. */
    val thumbnail: String? = null,
    val durationSeconds: Int? = null,
)

/** A choice in the audio or subtitle list. [id] is stable inside one list; [isOff] marks the row that turns the list off. */
internal data class MediaChoice(
    val id: Int,
    val title: String,
    val detail: String? = null,
    val isOff: Boolean = false,
)
