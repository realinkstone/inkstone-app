package moe.boundless.kmp.reader.common

/**
 * The constants and the naming of the novel share card file. The card is written as a PNG under `cacheDir/reader_share/` and shared
 * through the provider `<applicationId>.reader.share`, which the wiring task declares with a path file for [DIRECTORY]. Nothing
 * here touches the file system, so the names are tested on the JVM.
 */
internal object ReaderShare {
    /** The directory under the cache directory that holds the cards, and the `path` of the provider's `cache-path` entry. */
    const val DIRECTORY: String = "reader_share"

    /** The path file of the provider, `res/xml/reader_share_paths.xml`. */
    const val PATHS_RESOURCE: String = "reader_share_paths"

    /** The type the card is shared as. */
    const val MIME_TYPE: String = "image/png"

    private const val AUTHORITY_SUFFIX = ".reader.share"
    private const val FILE_PREFIX = "card_"
    private const val FILE_EXTENSION = ".png"

    /** The provider authority for an app whose application id is [applicationId]. */
    fun authority(applicationId: String): String = "$applicationId$AUTHORITY_SUFFIX"

    /** The file name of the card made at [stamp] (a clock reading in milliseconds): `card_<stamp>.png`, so cards sort by age. */
    fun cardFileName(stamp: Long): String = "$FILE_PREFIX$stamp$FILE_EXTENSION"

    /** True for a name [cardFileName] could have made, so a sweep of older cards never deletes anything else in the directory. */
    fun isCard(name: String): Boolean {
        if (!name.startsWith(FILE_PREFIX) || !name.endsWith(FILE_EXTENSION)) return false
        val stamp = name.substring(FILE_PREFIX.length, name.length - FILE_EXTENSION.length)
        return stamp.isNotEmpty() && stamp.all { it in '0'..'9' }
    }
}
