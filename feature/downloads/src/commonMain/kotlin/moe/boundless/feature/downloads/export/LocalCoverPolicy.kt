package moe.boundless.feature.downloads.export

import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

/**
 * Which local file a source or a library entry may name as a cover. A path counts only when it resolves, links followed,
 * to a file below one of the app's own folders: a cover, download or cache folder. Anything else (`/data/...`, a
 * `file:///` address, a `..` climb or a link out) is refused, so an export never copies another app's readable image.
 */
internal class LocalCoverPolicy(
    private val fileSystem: FileSystem,
    private val roots: suspend () -> List<Path>,
) {
    /** The real path of [path] when it is an existing file inside an allowed folder, else null. Blocking. */
    suspend fun allowed(path: Path): Path? {
        val real =
            try {
                if (!fileSystem.exists(path)) return null
                fileSystem.canonicalize(path)
            } catch (_: IOException) {
                return null
            }
        for (root in roots()) {
            val base =
                try {
                    fileSystem.canonicalize(root)
                } catch (_: IOException) {
                    continue
                }
            if (real.root == base.root && real.segments.size > base.segments.size &&
                real.segments.take(base.segments.size) == base.segments
            ) {
                return real
            }
        }
        return null
    }
}

/** The path [url] names when it is a local address (`file://` or a plain absolute path), else null. */
internal fun localPathOf(url: String): Path? =
    when {
        url.startsWith("file://") -> url.removePrefix("file://").toPath()
        url.startsWith("/") -> url.toPath()
        else -> null
    }
