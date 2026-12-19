package moe.boundless.data.local

/** Whether a stretch of bytes starts like a picture the apps can show, and which extension that picture carries. */
public object ImageSniff {
    /** The extension for the picture [head] starts like (`jpg`, `png`, `gif`, `bmp`, `webp`, `avif`), or null when it is none. */
    public fun extensionOf(head: ByteArray): String? =
        when {
            starts(head, 0xFF, 0xD8, 0xFF) -> "jpg"
            starts(head, 0x89, 0x50, 0x4E, 0x47) -> "png"
            starts(head, 0x47, 0x49, 0x46, 0x38) -> "gif"
            starts(head, 0x42, 0x4D) -> "bmp"
            head.size >= 12 && starts(head, 0x52, 0x49, 0x46, 0x46) && head.decodeToString(8, 12) == "WEBP" -> "webp"
            head.size >= 12 && head.decodeToString(4, 8) == "ftyp" && head.decodeToString(8, 12) in setOf("avif", "avis") -> "avif"
            else -> null
        }

    private fun starts(
        head: ByteArray,
        vararg prefix: Int,
    ): Boolean {
        if (head.size < prefix.size) return false
        for (i in prefix.indices) if ((head[i].toInt() and 0xFF) != prefix[i]) return false
        return true
    }
}
