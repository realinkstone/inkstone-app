package moe.boundless.data.local

import moe.boundless.data.local.format.isSafeEntryName
import okio.Path

/**
 * What a platform can do with a RAR archive (a CBR comic), which no shared code can: unpack it. Android and Apple use libarchive, which
 * reads RAR 3 and RAR 5. Without one, a CBR is reported as not importable yet.
 *
 * An extractor writes each file below `destination` at the place [RarEntries.target] gives and skips the entry when it gives none, so
 * the rule that keeps an entry from climbing out of the folder is one rule for every platform.
 */
public interface RarExtractor {
    /**
     * Unpacks [archive] below [destination] and returns how many bytes it wrote. Blocking: the importer calls it off the main thread.
     * Throws [RarException] with a sentence for the reader when the archive cannot be read, is damaged or is protected by a password.
     */
    public fun extract(
        archive: Path,
        destination: Path,
    ): Long
}

/** A RAR archive that could not be unpacked; [message] is for the reader. */
public class RarException(
    message: String,
) : Exception(message)

/** Where each file of an unpacked RAR archive goes. */
public object RarEntries {
    /** What the reader sees when the archive needs a password. */
    public const val PASSWORD_MESSAGE: String = "This CBR is protected by a password."

    /** What the reader sees for any other failure. */
    public const val UNREADABLE_MESSAGE: String = "This CBR could not be read."

    /**
     * The file to write for the entry [name] below [destination], as a path with `/` separators, or null to skip the entry: a name that
     * climbs out of the folder, an empty one, and the metadata archivers add beside the pages (`__MACOSX`, a name starting with a dot).
     */
    public fun target(
        destination: String,
        name: String,
    ): String? {
        if (name.isEmpty() || !isSafeEntryName(name)) return null
        val segments = name.split('/', '\\').filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.any { it.startsWith(".") || it == "__MACOSX" }) return null
        return destination.trimEnd('/') + "/" + segments.joinToString("/")
    }
}
