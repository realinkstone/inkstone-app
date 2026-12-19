package moe.boundless.data.downloads.export

import okio.FileSystem
import okio.Path
import okio.buffer
import okio.use

/** Writes a zip of stored entries for the code outside this module (the Google Drive copy of Local Files). */
public object StoredZip {
    /**
     * Writes [target] with the text entries [texts] first and then the files, each as `name to path`. The file is read twice per
     * entry and never held whole. Throws [moe.boundless.core.model.export.ExportException] when a file changes while it is read.
     */
    public fun write(
        fileSystem: FileSystem,
        target: Path,
        stamp: Long,
        texts: List<Pair<String, String>>,
        files: List<Pair<String, Path>>,
    ) {
        fileSystem.sink(target).buffer().use { sink ->
            val zip = ZipWriter(sink, stamp)
            for ((name, text) in texts) zip.addText(name, text)
            for ((name, path) in files) zip.addFile(name, fileSystem, path)
            zip.finish()
        }
    }
}
