package moe.boundless.data.local.format

/** The few `ComicInfo.xml` fields worth carrying into an imported title. Whatever the file lacks is null. */
public data class ComicInfo(
    val series: String? = null,
    val title: String? = null,
    val number: Double? = null,
    val summary: String? = null,
    val author: String? = null,
    /** The zero based page the file marks as the front cover. */
    val frontCoverPageIndex: Int? = null,
)

/** Reads `ComicInfo.xml`. A sidecar like this is best effort: a damaged file reads as no file, never as a failed import. */
public object ComicInfoReader {
    public fun read(bytes: ByteArray): ComicInfo? =
        try {
            val root = Markup.parse(bytes.decodeToString())

            fun text(tag: String): String? =
                root
                    .first(tag)
                    ?.innerText
                    ?.trim()
                    ?.ifEmpty { null }
            ComicInfo(
                series = text("Series"),
                title = text("Title"),
                number = text("Number")?.toDoubleOrNull(),
                summary = text("Summary"),
                author = text("Writer"),
                frontCoverPageIndex =
                    root
                        .all("Page")
                        .filter { it.attribute("Type") == "FrontCover" }
                        .firstNotNullOfOrNull { it.attribute("Image")?.toIntOrNull() },
            )
        } catch (_: Exception) {
            null
        }
}
