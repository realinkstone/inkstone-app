package moe.boundless.data.local.format

/** The files of an archive, read by name: what the book readers need and nothing more. */
public interface Archive {
    /** The names of the files in it (folders left out), as the archive spells them. */
    public fun names(): List<String>

    /** The bytes of the file named [name], or null when there is none. */
    public fun read(name: String): ByteArray?
}

/** An [Archive] held in memory, for tests and for files that are not on disk. */
public class MapArchive(
    private val files: Map<String, ByteArray>,
) : Archive {
    override fun names(): List<String> = files.keys.toList()

    override fun read(name: String): ByteArray? = files[name]
}

/** An archive entry that names a place outside the folder it is unpacked into. */
public class UnsafeArchiveException : Exception("This archive contains unsafe file paths and was not opened.")

/** An archive that unpacks to far more than its own size: a damaged or hostile file that would fill the device. */
public class ArchiveTooLargeException : Exception("This archive unpacks to far more than its own size, so it was not imported.")

/** Whether [name] is safe to write below a folder: not absolute and with no `..` segment, so an entry cannot climb out of it. */
public fun isSafeEntryName(name: String): Boolean {
    if (name.startsWith("/") || name.startsWith("\\")) return false
    return name.split('/', '\\').none { it == ".." }
}
