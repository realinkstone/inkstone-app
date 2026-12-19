@file:Suppress("DEPRECATION")

package moe.boundless.kmp.player.engine

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer

/**
 * The stock renderers, with the text renderer allowed to decode subtitle files while it draws them. The sideloaded WebVTT and SubRip
 * files are read as single sample sources (see [SubtitleSafeSources]), which the current Media3 decodes only on this path; the
 * subtitles inside a stream are parsed earlier and still work as before.
 *
 * A decoder that fails to start hands over to the next one the device has: a hardware HEVC decoder that refuses a 10 bit episode,
 * or one another app still holds, no longer ends the playback.
 */
@OptIn(UnstableApi::class, ExperimentalApi::class)
internal class SubtitleRenderers(
    context: Context,
) : DefaultRenderersFactory(context) {
    init {
        setEnableDecoderFallback(true)
    }

    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        val text = TextRenderer(output, outputLooper)
        text.experimentalSetLegacyDecodingEnabled(true)
        out.add(text)
    }
}
