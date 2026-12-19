package moe.boundless.data.downloads.export

import moe.boundless.core.model.export.ExportException
import moe.boundless.core.model.export.ExportMarkup
import okio.BufferedSink
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.buffer
import okio.use

/** A file given to [ZipWriter.addFile] could not be opened or read, before anything of it was written. */
internal class UnreadablePage : RuntimeException("A page could not be read.")

/**
 * Writes a zip archive of stored (uncompressed) entries to [sink], one entry at a time, so nothing but one entry is ever held. A
 * picture is already compressed, so storing is what a CBZ and an EPUB want, and the writer needs no deflate. Names are UTF-8. An
 * archive past 65535 entries or 4 GiB is written in the zip64 form. Every entry's size and checksum are known before its header is
 * written (a file is read twice), so no entry needs a data descriptor and `mimetype` of an EPUB is a plain first entry.
 */
internal class ZipWriter(
    private val sink: BufferedSink,
    private val stamp: Long,
) {
    private class Entry(
        val name: ByteArray,
        val crc: Int,
        val size: Long,
        val offset: Long,
    )

    private val entries = ArrayList<Entry>()
    private var position = 0L
    private val time: Int
    private val date: Int

    init {
        val t = ExportMarkup.utcFields(stamp)
        val year = (t.year - DOS_EPOCH_YEAR).coerceIn(0, MAX_DOS_YEAR)
        time = (t.hour shl 11) or (t.minute shl 5) or (t.second / 2)
        date = (year shl 9) or (t.month shl 5) or t.day
    }

    /** Adds an entry from memory. */
    fun addBytes(
        name: String,
        bytes: ByteArray,
    ) {
        header(name, Crc32.update(0, bytes), bytes.size.toLong())
        sink.write(bytes)
        position += bytes.size
    }

    /** Adds an entry with the text [content] in UTF-8. */
    fun addText(
        name: String,
        content: String,
    ) = addBytes(name, content.encodeToByteArray())

    /** Adds an entry with the bytes of the file at [path]. */
    fun addFile(
        name: String,
        fileSystem: FileSystem,
        path: Path,
    ) {
        var crc = 0
        var size = 0L
        val chunk = ByteArray(CHUNK)
        // Nothing is written until this pass is done, so a file that cannot be read leaves the archive as it was.
        try {
            fileSystem.source(path).buffer().use { source ->
                while (true) {
                    val read = source.read(chunk)
                    if (read < 0) break
                    crc = Crc32.update(crc, chunk, 0, read)
                    size += read
                }
            }
        } catch (_: IOException) {
            throw UnreadablePage()
        }
        header(name, crc, size)
        try {
            fileSystem.source(path).buffer().use { source ->
                var copied = 0L
                while (true) {
                    val read = source.read(chunk)
                    if (read < 0) break
                    copied += read
                    // A file that grew between the two reads would corrupt the entry.
                    if (copied > size) throw ExportException("A page changed while it was exported.")
                    sink.write(chunk, 0, read)
                }
                if (copied != size) throw ExportException("A page changed while it was exported.")
            }
        } catch (_: IOException) {
            throw ExportException("A page could not be read while it was exported.")
        }
        position += size
    }

    /** Writes the directory and the end record. The sink is flushed, not closed. */
    fun finish() {
        val directoryOffset = position
        for (entry in entries) writeDirectoryEntry(entry)
        val directorySize = position - directoryOffset
        val big = entries.size >= MAX_SHORT || directoryOffset >= MAX_INT || directorySize >= MAX_INT
        if (big) {
            val recordOffset = position
            sink.writeIntLe(ZIP64_END_SIGNATURE)
            sink.writeLongLe(ZIP64_END_SIZE)
            sink.writeShortLe(VERSION_ZIP64)
            sink.writeShortLe(VERSION_ZIP64)
            sink.writeIntLe(0)
            sink.writeIntLe(0)
            sink.writeLongLe(entries.size.toLong())
            sink.writeLongLe(entries.size.toLong())
            sink.writeLongLe(directorySize)
            sink.writeLongLe(directoryOffset)
            sink.writeIntLe(ZIP64_LOCATOR_SIGNATURE)
            sink.writeIntLe(0)
            sink.writeLongLe(recordOffset)
            sink.writeIntLe(1)
        }
        sink.writeIntLe(END_SIGNATURE)
        sink.writeShortLe(0)
        sink.writeShortLe(0)
        val count = if (entries.size >= MAX_SHORT) MAX_SHORT else entries.size
        sink.writeShortLe(count)
        sink.writeShortLe(count)
        sink.writeIntLe(if (directorySize >= MAX_INT) -1 else directorySize.toInt())
        sink.writeIntLe(if (directoryOffset >= MAX_INT) -1 else directoryOffset.toInt())
        sink.writeShortLe(0)
        sink.flush()
    }

    private fun header(
        name: String,
        crc: Int,
        size: Long,
    ) {
        if (size >= MAX_INT) throw ExportException("A page is too large to export.")
        val bytes = name.encodeToByteArray()
        entries += Entry(bytes, crc, size, position)
        sink.writeIntLe(LOCAL_SIGNATURE)
        sink.writeShortLe(VERSION)
        sink.writeShortLe(FLAG_UTF8)
        sink.writeShortLe(0)
        sink.writeShortLe(time)
        sink.writeShortLe(date)
        sink.writeIntLe(crc)
        sink.writeIntLe(size.toInt())
        sink.writeIntLe(size.toInt())
        sink.writeShortLe(bytes.size)
        sink.writeShortLe(0)
        sink.write(bytes)
        position += LOCAL_FIXED + bytes.size
    }

    private fun writeDirectoryEntry(entry: Entry) {
        val zip64 = entry.offset >= MAX_INT
        val extra = if (zip64) ZIP64_EXTRA else 0
        sink.writeIntLe(DIRECTORY_SIGNATURE)
        sink.writeShortLe(VERSION)
        sink.writeShortLe(if (zip64) VERSION_ZIP64 else VERSION)
        sink.writeShortLe(FLAG_UTF8)
        sink.writeShortLe(0)
        sink.writeShortLe(time)
        sink.writeShortLe(date)
        sink.writeIntLe(entry.crc)
        sink.writeIntLe(entry.size.toInt())
        sink.writeIntLe(entry.size.toInt())
        sink.writeShortLe(entry.name.size)
        sink.writeShortLe(extra)
        sink.writeShortLe(0)
        sink.writeShortLe(0)
        sink.writeShortLe(0)
        sink.writeIntLe(0)
        sink.writeIntLe(if (zip64) -1 else entry.offset.toInt())
        sink.write(entry.name)
        if (zip64) {
            sink.writeShortLe(ZIP64_EXTRA_ID)
            sink.writeShortLe(ZIP64_EXTRA_DATA)
            sink.writeLongLe(entry.offset)
        }
        position += DIRECTORY_FIXED + entry.name.size + extra
    }

    private companion object {
        const val CHUNK = 64 * 1024
        const val LOCAL_SIGNATURE = 0x04034b50
        const val DIRECTORY_SIGNATURE = 0x02014b50
        const val END_SIGNATURE = 0x06054b50
        const val ZIP64_END_SIGNATURE = 0x06064b50
        const val ZIP64_LOCATOR_SIGNATURE = 0x07064b50
        const val ZIP64_END_SIZE = 44L
        const val VERSION = 20
        const val VERSION_ZIP64 = 45
        const val FLAG_UTF8 = 0x0800
        const val LOCAL_FIXED = 30
        const val DIRECTORY_FIXED = 46
        const val ZIP64_EXTRA = 12
        const val ZIP64_EXTRA_ID = 0x0001
        const val ZIP64_EXTRA_DATA = 8
        const val MAX_SHORT = 0xFFFF
        const val MAX_INT = 0xFFFFFFFFL
        const val DOS_EPOCH_YEAR = 1980
        const val MAX_DOS_YEAR = 127
    }
}
