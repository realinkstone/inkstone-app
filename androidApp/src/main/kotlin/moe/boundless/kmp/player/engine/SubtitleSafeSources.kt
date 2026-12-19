package moe.boundless.kmp.player.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsDataSourceFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.SingleSampleMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import moe.boundless.kmp.player.logic.StreamMime

/**
 * Builds the sources of an item the usual way, merging in the separate audio files a stream names, and reads each sideloaded subtitle file (WebVTT or SubRip) as a single sample source
 * that treats a load error as the end of the file. A subtitle address that fails then costs only the subtitle: the stock path lets
 * one bad address end the whole playback.
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
internal class SubtitleSafeSources(
    private val delegate: DefaultMediaSourceFactory,
    private val dataSource: DataSource.Factory,
    private val uncached: DataSource.Factory = dataSource,
) : MediaSource.Factory {
    private var errorPolicy: LoadErrorHandlingPolicy? = null
    private var drm: DrmSessionManagerProvider? = null

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        drm = drmSessionManagerProvider
        delegate.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        errorPolicy = loadErrorHandlingPolicy
        delegate.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = delegate.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val subtitles = mediaItem.localConfiguration?.subtitleConfigurations.orEmpty()
        val audio = MediaItems.audioUrls(mediaItem)
        if (subtitles.isEmpty() && audio.isEmpty()) return mainSource(mediaItem)
        val main = mainSource(mediaItem.buildUpon().setSubtitleConfigurations(emptyList()).build())
        val voices = audio.map { delegate.createMediaSource(audioItem(it)) }
        val sides =
            subtitles.map { configuration ->
                val factory =
                    SingleSampleMediaSource
                        .Factory(
                            ShiftingSubtitleDataSource.Factory(dataSource),
                        ).setTreatLoadErrorsAsEndOfStream(true)
                errorPolicy?.let { factory.setLoadErrorHandlingPolicy(it) }
                factory.createMediaSource(configuration, C.TIME_UNSET)
            }
        return MergingMediaSource(main, *voices.toTypedArray(), *sides.toTypedArray())
    }

    /**
     * The stream itself. A playlist is read by an HLS source whose playlists and keys never touch the video cache: a playlist can
     * change under the same address, and one whose address has no extension looked like media to the cache, which then served a stale
     * copy whose signed segment addresses had expired. A playlist whose source sent its AES-128 key (`PlaybackItem.hlsKey`) has the
     * key put in place of the key address. Everything else is the stock path.
     */
    private fun mainSource(item: MediaItem): MediaSource {
        if (item.localConfiguration?.mimeType != MimeTypes.APPLICATION_M3U8) return delegate.createMediaSource(item)
        val factory =
            HlsMediaSource
                .Factory(MediaOnlyCached(media = dataSource, other = uncached))
                // As the stock factory does, so subtitles inside the stream are read the same way on both paths.
                .experimentalParseSubtitlesDuringExtraction(true)
        MediaItems.hlsKey(item)?.let { factory.setPlaylistParserFactory(KeyedHlsPlaylistParserFactory(it)) }
        errorPolicy?.let { factory.setLoadErrorHandlingPolicy(it) }
        drm?.let { factory.setDrmSessionManagerProvider(it) }
        return factory.createMediaSource(item)
    }

    private fun audioItem(url: String): MediaItem {
        val builder = MediaItem.Builder().setUri(url)
        StreamMime.of(url)?.let { builder.setMimeType(it) }
        return builder.build()
    }
}

/** The segments of an HLS stream through [media], with its disk cache; its playlists and keys through [other], without. */
@OptIn(UnstableApi::class)
internal class MediaOnlyCached(
    private val media: DataSource.Factory,
    private val other: DataSource.Factory,
) : HlsDataSourceFactory {
    override fun createDataSource(dataType: Int): DataSource =
        if (dataType == C.DATA_TYPE_MEDIA || dataType == C.DATA_TYPE_MEDIA_INITIALIZATION) {
            media.createDataSource()
        } else {
            other.createDataSource()
        }
}
