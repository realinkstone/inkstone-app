package moe.boundless.kmp.player.logic

/** The name an exported video is shared under. */
internal object ExportNames {
    private val ILLEGAL = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private const val MAX_LENGTH = 80

    /** "Title - Episode 3.mp4": the parts joined, characters a file name cannot hold dropped, the extension of the address kept. */
    fun fileName(
        title: String,
        subtitle: String,
        address: String,
    ): String {
        val base =
            listOf(title, subtitle)
                .filter { it.isNotBlank() }
                .joinToString(" - ")
                .replace(ILLEGAL, " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(MAX_LENGTH)
                .trim()
                .ifEmpty { "video" }
        return "$base.${extension(address)}"
    }

    /** mp4, m4v, webm or mkv from the address; mp4 when it ends in none of them. */
    fun extension(address: String): String {
        val path = address.substringBefore('#').substringBefore('?').lowercase()
        return listOf("mp4", "m4v", "webm", "mkv").firstOrNull { path.endsWith(".$it") } ?: "mp4"
    }

    /** The media type to share the exported file as. */
    fun mimeType(fileName: String): String =
        when (fileName.substringAfterLast('.').lowercase()) {
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            else -> "video/mp4"
        }
}
