package moe.boundless.desktop.images

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * The pictures that are files on this machine: the cover of an imported title and, later, the pages of a downloaded chapter. The
 * shared code names one as `file://` and then the absolute path, not URL encoded, so the path of a Windows drive follows the two
 * slashes directly (`file://C:\Users\...`). A picture like that is read in place and never copied into the picture cache.
 */
internal object LocalImageFiles {
    private const val SCHEME = "file://"

    /** The file the address [url] names, or null when it is not a `file://` address or names no valid path. */
    fun fileOf(url: String): Path? {
        if (!url.startsWith(SCHEME, ignoreCase = true)) return null
        var rest = url.substring(SCHEME.length)
        // A browser style address has a slash before the drive letter: file:///C:/Users/.
        if (rest.length >= DRIVE_PREFIX && rest[0] == '/' && rest[2] == ':') rest = rest.substring(1)
        return try {
            Paths.get(rest)
        } catch (e: java.nio.file.InvalidPathException) {
            null
        }
    }

    /** The bytes of the picture at [file], or null when it cannot be read. Blocking. */
    fun read(file: Path): ByteArray? =
        try {
            if (Files.isRegularFile(file)) Files.readAllBytes(file) else null
        } catch (e: java.io.IOException) {
            null
        }

    private const val DRIVE_PREFIX = 3
}
