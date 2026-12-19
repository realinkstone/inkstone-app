package moe.boundless.desktop.webview

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * The sites the browser has loaded, kept in a small file. A browser cannot be asked to empty the web storage of every site at once,
 * only of one named site at a time, so "clear browser data" needs the list.
 */
internal class OriginLog(
    private val file: Path,
) {
    private val seen: MutableSet<String> by lazy { load() }

    /** Notes the site of [url], once. */
    fun record(url: String) {
        val origin = HostJson.originOf(url) ?: return
        synchronized(this) {
            if (!seen.add(origin)) return
            runCatching {
                Files.createDirectories(file.parent)
                Files.writeString(file, origin + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND)
            }
        }
    }

    fun all(): List<String> = synchronized(this) { seen.toList() }

    /** Forgets every site, after the browser's data was cleared. */
    fun clear() {
        synchronized(this) {
            seen.clear()
            runCatching { Files.deleteIfExists(file) }
        }
    }

    private fun load(): MutableSet<String> =
        runCatching { Files.readAllLines(file).filter { it.isNotBlank() }.toMutableSet() }.getOrDefault(mutableSetOf())
}
