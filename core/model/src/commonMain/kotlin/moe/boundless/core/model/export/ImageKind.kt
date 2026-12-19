package moe.boundless.core.model.export

/** The picture types a saved page can be, from the first bytes of its file. */
public enum class ImageKind(
    public val extension: String,
    public val mediaType: String,
    /** Types every EPUB reader, Kindle included, can show. */
    public val isEpubSafe: Boolean,
) {
    Jpeg("jpg", "image/jpeg", true),
    Png("png", "image/png", true),
    Gif("gif", "image/gif", true),
    Webp("webp", "image/webp", false),
    Bmp("bmp", "image/bmp", false),
    Avif("avif", "image/avif", false),
    Unknown("jpg", "image/jpeg", false),
    ;

    public companion object {
        /** The type the first bytes [head] (16 are enough) show. */
        public fun of(head: ByteArray): ImageKind =
            when {
                head.size >= 3 && head.byteAt(0) == 0xFF && head.byteAt(1) == 0xD8 && head.byteAt(2) == 0xFF -> Jpeg
                head.size >= 8 && head.byteAt(0) == 0x89 && head.ascii(1, "PNG") && head.byteAt(4) == 0x0D && head.byteAt(5) == 0x0A -> Png
                head.ascii(0, "GIF8") -> Gif
                head.ascii(0, "RIFF") && head.ascii(8, "WEBP") -> Webp
                head.ascii(0, "BM") -> Bmp
                head.ascii(4, "ftypavi") -> Avif
                else -> Unknown
            }

        private fun ByteArray.byteAt(index: Int): Int = this[index].toInt() and 0xFF

        private fun ByteArray.ascii(
            offset: Int,
            text: String,
        ): Boolean {
            if (size < offset + text.length) return false
            for (i in text.indices) if (this[offset + i].toInt() != text[i].code) return false
            return true
        }
    }
}
