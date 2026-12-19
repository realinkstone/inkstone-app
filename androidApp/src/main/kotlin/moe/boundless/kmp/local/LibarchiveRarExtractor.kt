package moe.boundless.kmp.local

import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import moe.boundless.data.local.RarEntries
import moe.boundless.data.local.RarException
import moe.boundless.data.local.RarExtractor
import okio.Path
import java.io.File

/**
 * [RarExtractor] over libarchive, which reads RAR 3 and RAR 5 (a CBR of today is often RAR 5, which JUnRar cannot open). Each file is
 * streamed straight into its target with `readDataIntoFd`, so a large archive is never held in memory. A folder entry is not written;
 * the folders a file needs are made when it is.
 */
internal class LibarchiveRarExtractor : RarExtractor {
    override fun extract(
        archive: Path,
        destination: Path,
    ): Long {
        val reader =
            try {
                Archive.readNew()
            } catch (e: ArchiveException) {
                throw RarException(RarEntries.UNREADABLE_MESSAGE)
            }
        try {
            Archive.readSupportFilterAll(reader)
            Archive.readSupportFormatRar(reader)
            Archive.readSupportFormatRar5(reader)
            Archive.readOpenFileName(reader, archive.toString().encodeToByteArray(), BLOCK_BYTES)
            var written = 0L
            while (true) {
                val entry = Archive.readNextHeader(reader)
                if (entry == 0L) break
                if (ArchiveEntry.filetype(entry) != ArchiveEntry.AE_IFREG) continue
                val name = ArchiveEntry.pathnameUtf8(entry) ?: continue
                val target = RarEntries.target(destination.toString(), name)?.let(::File) ?: continue
                target.parentFile?.mkdirs()
                ParcelFileDescriptor.open(target, MODE).use { fd -> Archive.readDataIntoFd(reader, fd.fd) }
                written += target.length()
            }
            return written
        } catch (e: ArchiveException) {
            throw RarException(messageOf(e))
        } finally {
            runCatching { Archive.readClose(reader) }
            runCatching { Archive.readFree(reader) }
        }
    }

    // libarchive says "passphrase" or "encrypted" when it needs a password for an entry or the headers.
    private fun messageOf(failure: ArchiveException): String {
        val text = failure.message.orEmpty().lowercase()
        return if ("passphrase" in text || "encrypted" in text ||
            "password" in text
        ) {
            RarEntries.PASSWORD_MESSAGE
        } else {
            RarEntries.UNREADABLE_MESSAGE
        }
    }

    private companion object {
        const val BLOCK_BYTES = 65_536L
        const val MODE = ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE or ParcelFileDescriptor.MODE_WRITE_ONLY
    }
}
