package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ImageKind
import okio.Path

/** A picture written for an EPUB: its type, which is [ImageKind.Jpeg] or [ImageKind.Png], and its size in pixels. */
public data class TranscodedImage(
    val kind: ImageKind,
    val width: Int,
    val height: Int,
)

/**
 * What each platform supplies so a page an e-reader or a PDF may not take (WebP, AVIF, a bitmap, a picture with transparency)
 * goes in as a picture they can. Nothing is thrown away on the way: a source that was lossless comes out as a PNG, one that was lossy
 * as a JPEG at the highest quality, and a picture with transparency as a PNG. Blocking and never throws: the export runs it off the
 * main thread and skips a page it returns null for.
 */
public interface EpubImageTranscoder {
    /**
     * Reads the picture at [source], writes it to [target] as JPEG or PNG, and says what it wrote; null when it cannot be decoded.
     * With [opaque] a picture with transparency is laid on white, so the result has no alpha channel (a PDF page needs that).
     * With [lossless] the result is a PNG whatever the picture is, so no pixel changes; without it a picture with no transparency is
     * a JPEG at quality 100.
     */
    public fun transcode(
        source: Path,
        target: Path,
        opaque: Boolean = false,
        lossless: Boolean = false,
    ): TranscodedImage?
}

/** The transcoder of a build that has none: every page that needs one is skipped. */
public object NoEpubImageTranscoder : EpubImageTranscoder {
    override fun transcode(
        source: Path,
        target: Path,
        opaque: Boolean,
        lossless: Boolean,
    ): TranscodedImage? = null
}
