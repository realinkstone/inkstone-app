package moe.boundless.kmp.player.engine

import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import moe.boundless.kmp.player.logic.StreamMime
import moe.boundless.kmp.player.logic.SubtitleFormat
import moe.boundless.kmp.player.logic.SubtitleKinds
import moe.boundless.kmp.player.logic.SubtitleOffsets
import moe.boundless.kmp.player.model.AudioSource
import moe.boundless.kmp.player.model.PlaybackItem
import moe.boundless.kmp.player.model.SubtitleSource

/** Turns a [PlaybackItem] into the Media3 item the player and Cast take. */
internal object MediaItems {
    /**
     * The item to play. [saved] is the saved copy of the episode when it plays from the download cache (it carries the stream's
     * address, its type and the cache key); [mimeOverride] replaces the type the address suggests, for the retry as a playlist.
     * Every subtitle file rides along as a sideloaded track, read with the same request headers as the stream; the file the viewer
     * added last is the one that starts selected.
     */
    fun build(
        item: PlaybackItem,
        saved: MediaItem?,
        mimeOverride: String? = null,
    ): MediaItem {
        val base =
            saved?.buildUpon()
                ?: MediaItem
                    .Builder()
                    .setUri(
                        item.url,
                    ).setMimeType(mimeOverride ?: item.mimeType ?: StreamMime.of(item.url) ?: StreamMime.FALLBACK)
        // A saved copy brings its own subtitle files (see [withSaved]); the stream's remote ones are not asked for with no connection.
        val kept = saved?.localConfiguration?.subtitleConfigurations.orEmpty()
        val subtitles = if (saved != null) item.addedSubtitles else item.allSubtitles
        val chosen = item.addedSubtitles.lastOrNull()
        if (saved == null && (item.audioFiles.isNotEmpty() || item.hlsKey != null)) base.setRequestMetadata(requestMetadata(item))
        return base
            .setMediaId(item.id)
            .setMediaMetadata(metadata(item))
            .setSubtitleConfigurations(kept + subtitles.map { configuration(it, isDefault = it == chosen) })
            .build()
    }

    /**
     * The saved copy [base] with what was kept beside its video: the subtitle files [subtitles] (by file address) and the addresses
     * [audioUrls] of its separate audio files, which play from the download cache. [base] itself when there is neither.
     */
    fun withSaved(
        base: MediaItem,
        subtitles: List<SubtitleSource>,
        audioUrls: List<String>,
    ): MediaItem {
        if (subtitles.isEmpty() && audioUrls.isEmpty()) return base
        val builder = base.buildUpon()
        if (subtitles.isNotEmpty()) builder.setSubtitleConfigurations(subtitles.map { configuration(it, isDefault = false) })
        if (audioUrls.isNotEmpty()) {
            val extras = Bundle().apply { putStringArray(EXTRA_AUDIO, audioUrls.toTypedArray()) }
            builder.setRequestMetadata(
                MediaItem.RequestMetadata
                    .Builder()
                    .setExtras(extras)
                    .build(),
            )
        }
        return builder.build()
    }

    /** The addresses of the separate audio files an item carries; [SubtitleSafeSources] merges them with the video. */
    fun audioUrls(item: MediaItem): List<String> =
        item.requestMetadata.extras
            ?.getStringArray(EXTRA_AUDIO)
            ?.toList()
            .orEmpty()

    /** The AES-128 key the item carries (`PlaybackItem.hlsKey`) as 16 bytes, or null. */
    fun hlsKey(item: MediaItem): ByteArray? = HlsKeys.bytesOf(item.requestMetadata.extras?.getString(EXTRA_HLS_KEY))

    private fun requestMetadata(item: PlaybackItem): MediaItem.RequestMetadata =
        MediaItem.RequestMetadata
            .Builder()
            .setExtras(
                Bundle().apply {
                    if (item.audioFiles.isNotEmpty()) putStringArray(EXTRA_AUDIO, item.audioFiles.map { it.url }.toTypedArray())
                    item.hlsKey?.let { putString(EXTRA_HLS_KEY, it) }
                },
            ).build()

    private const val EXTRA_AUDIO = "boundless.audio.urls"
    private const val EXTRA_HLS_KEY = "boundless.hls.key"

    // The notification and the Cast screen name the episode, over the series; a file with no episode name keeps its own.
    private fun metadata(item: PlaybackItem): MediaMetadata {
        val builder =
            MediaMetadata
                .Builder()
                .setTitle(item.notificationTitle)
                .setDisplayTitle(item.notificationTitle)
                .setSubtitle(item.subtitle)
                .setArtist(item.notificationArtist)
        item.artwork?.let { builder.setArtworkUri(it.toUri()) }
        return builder.build()
    }

    private fun configuration(
        source: SubtitleSource,
        isDefault: Boolean,
    ): MediaItem.SubtitleConfiguration {
        val mime = source.mimeType ?: (SubtitleFormat.detect(source.url, null) ?: SubtitleFormat.WebVtt).mimeType
        // The reader of the file looks the shift and the SubRip kind up by address when it opens it (see ShiftingSubtitleDataSource).
        SubtitleOffsets.set(source.url, source.offsetMs)
        SubtitleKinds.set(source.url, mime == SubtitleFormat.SubRip.mimeType)
        return MediaItem.SubtitleConfiguration
            .Builder(source.url.toUri())
            .setMimeType(mime)
            .setLanguage(source.language.ifBlank { null })
            .setLabel(source.label.ifBlank { null })
            .setSelectionFlags(if (isDefault) C.SELECTION_FLAG_DEFAULT else 0)
            .build()
    }
}
