package moe.boundless.data.local.format

/** What a file's own bytes say it is, whatever extension it carries. */
public enum class DetectedFormat {
    Zip,
    Pdf,
    Rar,
    Mobi,
    Image,
    Text,
    Unknown,
}

/** Which kind of book a zip is: an EPUB has a `META-INF/container.xml`, anything else is a comic archive. */
public enum class ZipKind {
    Epub,
    Cbz,
}

/** Magic bytes first; the extension is only ever the last word, and only for plain text. */
public object FormatDetection {
    /** The format of a file named [fileName] whose first bytes are [head] (at least the first 68; more is fine). */
    public fun detect(
        head: ByteArray,
        fileName: String,
    ): DetectedFormat {
        if (head.startsWith(0x50, 0x4B) && (head.size < 3 || head[2].toInt() in ZIP_THIRD_BYTES)) return DetectedFormat.Zip
        if (head.startsWith(0x25, 0x50, 0x44, 0x46)) return DetectedFormat.Pdf
        if (isRar(head)) return DetectedFormat.Rar
        if (isMobi(head)) return DetectedFormat.Mobi
        if (isImage(head)) return DetectedFormat.Image
        val lower = fileName.lowercase()
        if ((lower.endsWith(".txt") || lower.endsWith(".md")) && head.none { it.toInt() == 0 }) return DetectedFormat.Text
        return DetectedFormat.Unknown
    }

    /** An EPUB is a zip with a container.xml under META-INF, a comic archive is every other zip. [entryNames] are the zip's entries. */
    public fun zipKind(entryNames: Collection<String>): ZipKind = if ("META-INF/container.xml" in entryNames) ZipKind.Epub else ZipKind.Cbz

    /** Whether [name] ends in an image extension the readers show. */
    public fun hasImageExtension(name: String): Boolean {
        val lower = name.lowercase()
        return IMAGE_EXTENSIONS.any { lower.endsWith(it) }
    }

    /** Whether a file called [name] is worth copying for a folder import: a picture, or a book or archive the importer reads. */
    public fun isImportCandidate(name: String): Boolean =
        hasImageExtension(name) || name.lowercase().substringAfterLast('.', "") in BOOK_EXTENSIONS

    /** The extensions of the books and archives an import reads, besides pictures. */
    public val BOOK_EXTENSIONS: Set<String> = setOf("cbz", "zip", "cbr", "rar", "epub", "mobi", "azw", "azw3", "prc", "pdf", "txt", "md")

    /** The extensions of the pictures a page can be. */
    public val IMAGE_EXTENSIONS: List<String> = listOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp")

    private val ZIP_THIRD_BYTES = setOf(0x03, 0x05, 0x07)

    private fun ByteArray.startsWith(vararg prefix: Int): Boolean {
        if (size < prefix.size) return false
        for (i in prefix.indices) if ((this[i].toInt() and 0xFF) != prefix[i]) return false
        return true
    }

    private fun isRar(head: ByteArray): Boolean =
        head.startsWith(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00) || head.startsWith(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)

    // A Palm database names its type and creator at offsets 60 and 64: BOOKMOBI is the mark of every real Mobipocket file.
    private fun isMobi(head: ByteArray): Boolean = head.size >= 68 && head.decodeToString(60, 68) == "BOOKMOBI"

    private fun isImage(head: ByteArray): Boolean =
        head.startsWith(0xFF, 0xD8, 0xFF) ||
            head.startsWith(0x89, 0x50, 0x4E, 0x47) ||
            head.startsWith('G'.code, 'I'.code, 'F'.code, '8'.code, '7'.code, 'a'.code) ||
            head.startsWith('G'.code, 'I'.code, 'F'.code, '8'.code, '9'.code, 'a'.code) ||
            (head.size >= 12 && head.startsWith('R'.code, 'I'.code, 'F'.code, 'F'.code) && head.decodeToString(8, 12) == "WEBP")
}
