package moe.boundless.data.local.folders

import moe.boundless.core.model.text.NaturalSort
import moe.boundless.data.local.LocalMedium
import okio.ByteString.Companion.encodeUtf8

/** The deepest level of folders below the chosen one that a scan reads. */
public const val MAX_FOLDER_DEPTH: Int = 8

/** A file or directory seen inside a library folder. */
public class FolderEntry(
    /** The `/` separated path below the library folder. */
    public val relPath: String,
    public val size: Long,
    public val mtimeMs: Long,
    public val isDir: Boolean,
    /** What the platform needs to read it back: a document id or an absolute path. */
    public val ref: String? = null,
) {
    public val name: String get() = relPath.substringAfterLast('/')
    internal val fingerprint: String get() = "$size:$mtimeMs"
}

/** One chapter a scan would import: a book file, or a folder of pictures. */
internal class PlannedChapter(
    val sourceKey: String,
    val seriesId: String,
    val title: String,
    val fingerprint: String,
    /** The one file of a file chapter, or the page pictures of an image folder. */
    val files: List<FolderEntry>,
    val isImageFolder: Boolean,
)

internal class PlannedSeries(
    val id: String,
    val seriesKey: String,
    val title: String,
    val medium: LocalMedium,
    val chapters: List<PlannedChapter>,
    val sidecar: FolderEntry?,
)

/** A chapter an earlier scan imported, as the database knows it. */
internal class ExistingChapter(
    val id: String,
    val seriesId: String,
    val sourceKey: String,
    val fingerprint: String?,
    val missing: Boolean,
)

internal class ChapterUpdate(
    val existing: ExistingChapter,
    val planned: PlannedChapter,
)

/** A chapter whose file moved inside the folder: the same bytes under a new path. */
internal class ChapterRekey(
    val existing: ExistingChapter,
    val planned: PlannedChapter,
)

internal class ScanPlan(
    val series: List<PlannedSeries>,
    val toAdd: List<PlannedChapter>,
    val toUpdate: List<ChapterUpdate>,
    val toRestore: List<ExistingChapter>,
    val toRekey: List<ChapterRekey>,
    val toMarkMissing: List<ExistingChapter>,
    /** Changed or new files whose last import failed at this same fingerprint. */
    val skippedFailed: List<PlannedChapter>,
    /** The listing came back empty for a folder that had content: treated as unreadable, not as everything deleted. */
    val listingSuspect: Boolean,
)

/** Turns a directory listing into series and chapters, then diffs that against what an earlier scan imported. */
internal object FolderPlanner {
    private val COMIC_EXTENSIONS = setOf("cbz", "cbr", "zip", "rar", "pdf")
    private val NOVEL_EXTENSIONS = setOf("epub", "mobi", "azw", "azw3", "prc")
    private val TEXT_EXTENSIONS = setOf("txt", "md")
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    private val SIDECAR_BASES = setOf("cover", "folder", "poster")
    private val SIDECAR_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
    private val IGNORED_NAMES = setOf("thumbs.db", "desktop.ini", "@eadir", "#recycle", "__macosx")
    private val NOTE_BASES = setOf("readme", "license", "licence", "changelog", "copying")

    private const val ID_HASH_LENGTH = 12
    private const val CHAPTER_HASH_LENGTH = 16

    fun seriesIdFor(
        folderId: String,
        seriesKey: String,
        medium: LocalMedium,
    ): String = "lf-$folderId-${sha1Hex("$seriesKey|${medium.stored}").substring(0, ID_HASH_LENGTH)}"

    /** A stable chapter id for [sourceKey], widened with a counter when the plain one is taken (a chapter that moved away left its id). */
    fun chapterIdFor(
        sourceKey: String,
        taken: Set<String>,
    ): String {
        val base = "c-${sha1Hex(sourceKey).substring(0, CHAPTER_HASH_LENGTH)}"
        var id = base
        var n = 2
        while (id in taken) {
            id = "$base-$n"
            n++
        }
        return id
    }

    private fun sha1Hex(value: String): String = value.encodeUtf8().sha1().hex()

    private fun extensionOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) "" else name.substring(dot + 1).lowercase()
    }

    private fun baseOf(name: String): String {
        val dot = name.lastIndexOf('.')
        return (if (dot <= 0) name else name.substring(0, dot)).lowercase()
    }

    private fun parentOf(relPath: String): String {
        val slash = relPath.lastIndexOf('/')
        return if (slash < 0) "" else relPath.substring(0, slash)
    }

    private fun titleFromFileName(name: String): String {
        val dot = name.lastIndexOf('.')
        val base = if (dot <= 0) name else name.substring(0, dot)
        return base.replace(Regex("[_\\-]+"), " ").trim()
    }

    private fun isIgnoredPath(segments: List<String>): Boolean = segments.any { it.startsWith(".") || it.lowercase() in IGNORED_NAMES }

    fun underPrefix(
        key: String,
        prefix: String,
    ): Boolean = prefix.isEmpty() || key == prefix || key.startsWith("$prefix/")

    private class Item(
        val sourceKey: String,
        val title: String,
        val files: List<FolderEntry>,
        val isImage: Boolean,
    )

    private fun folderFingerprint(files: List<FolderEntry>): String {
        var total = 0L
        var newest = 0L
        for (f in files) {
            total += f.size
            if (f.mtimeMs > newest) newest = f.mtimeMs
        }
        return "${files.size}:$total:$newest"
    }

    // [pictureBooks] are the relative paths of EPUBs that are made of pictures (manga): comics by what is in them, though they sort as
    // books by extension.
    @Suppress("LongMethod", "CyclomaticComplexMethod", "CognitiveComplexMethod", "LongParameterList")
    fun plan(
        folderId: String,
        entries: List<FolderEntry>,
        existing: List<ExistingChapter>,
        incompletePrefixes: Set<String> = emptySet(),
        truncated: Boolean = false,
        skipped: Map<String, SkippedEntry> = emptyMap(),
        ignoredSeriesIds: Set<String> = emptySet(),
        manual: Boolean = false,
        pictureBooks: Set<String> = emptySet(),
    ): ScanPlan {
        val files =
            entries.filter { entry ->
                if (entry.isDir) return@filter false
                val segments = entry.relPath.split('/')
                segments.size <= MAX_FOLDER_DEPTH + 1 && !isIgnoredPath(segments)
            }

        val byTop = LinkedHashMap<String, MutableList<FolderEntry>>()
        val rootFiles = ArrayList<FolderEntry>()
        for (f in files) {
            val slash = f.relPath.indexOf('/')
            if (slash < 0) rootFiles += f else byTop.getOrPut(f.relPath.substring(0, slash)) { ArrayList() } += f
        }

        val series = ArrayList<PlannedSeries>()

        fun build(
            seriesKey: String,
            title: String,
            medium: LocalMedium,
            items: MutableList<Item>,
            sidecar: FolderEntry?,
        ): PlannedSeries? {
            if (items.isEmpty()) return null
            val id = seriesIdFor(folderId, seriesKey, medium)
            if (id in ignoredSeriesIds) return null
            items.sortWith { a, b -> NaturalSort.compare(a.sourceKey, b.sourceKey) }
            return PlannedSeries(
                id = id,
                seriesKey = seriesKey,
                title = title,
                medium = medium,
                sidecar = sidecar,
                chapters =
                    items.map { i ->
                        PlannedChapter(
                            sourceKey = i.sourceKey,
                            seriesId = id,
                            title = i.title,
                            fingerprint = if (i.isImage) folderFingerprint(i.files) else i.files.first().fingerprint,
                            files = i.files,
                            isImageFolder = i.isImage,
                        )
                    },
            )
        }

        for (f in rootFiles) {
            val ext = extensionOf(f.name)
            val medium =
                when {
                    ext in COMIC_EXTENSIONS || f.relPath in pictureBooks -> {
                        LocalMedium.Comics
                    }

                    ext in NOVEL_EXTENSIONS || ext in TEXT_EXTENSIONS -> {
                        if (ext in TEXT_EXTENSIONS && baseOf(f.name) in NOTE_BASES) continue
                        LocalMedium.Novel
                    }

                    else -> {
                        continue
                    }
                }
            build(
                f.relPath,
                titleFromFileName(f.name),
                medium,
                mutableListOf(Item(f.relPath, titleFromFileName(f.name), listOf(f), false)),
                null,
            )?.let {
                series +=
                    it
            }
        }

        for (top in byTop.keys.sortedWith { a, b -> NaturalSort.compare(a, b) }) {
            val group = byTop.getValue(top)
            val byDir = LinkedHashMap<String, MutableList<FolderEntry>>()
            for (f in group) byDir.getOrPut(parentOf(f.relPath)) { ArrayList() } += f

            val hasFiles = HashMap<String, Boolean>()
            val images = HashMap<String, MutableList<FolderEntry>>()
            for ((dir, inDir) in byDir) {
                for (f in inDir) {
                    val ext = extensionOf(f.name)
                    if (ext in IMAGE_EXTENSIONS) {
                        images.getOrPut(dir) { ArrayList() } += f
                    } else if (ext in COMIC_EXTENSIONS || ext in NOVEL_EXTENSIONS || ext in TEXT_EXTENSIONS) {
                        hasFiles[dir] = true
                    }
                }
            }

            val dirs = LinkedHashSet<String>()
            dirs += top
            dirs += byDir.keys
            for (d in byDir.keys.toList()) {
                var p = d
                while (p.contains('/')) {
                    p = parentOf(p)
                    dirs += p
                }
            }
            val ordered = dirs.sortedByDescending { it.split('/').size }
            val below = HashMap<String, Boolean>()
            val isChapterDir = LinkedHashMap<String, Boolean>()
            for (d in ordered) {
                isChapterDir[d] = (images[d]?.isNotEmpty() == true) && hasFiles[d] != true && below[d] != true
                if (d != top) {
                    val parent = parentOf(d)
                    if (isChapterDir[d] == true || hasFiles[d] == true || below[d] == true) below[parent] = true
                }
            }

            val comics = ArrayList<Item>()
            val novels = ArrayList<Item>()
            val texts = ArrayList<Item>()
            for ((d, chapterDir) in isChapterDir) {
                if (!chapterDir) continue
                val pages = images.getValue(d).sortedWith { a, b -> NaturalSort.compare(a.relPath, b.relPath) }
                comics += Item(d, d.substringAfterLast('/'), pages, true)
            }
            for (f in group) {
                val ext = extensionOf(f.name)
                when {
                    ext in COMIC_EXTENSIONS || f.relPath in pictureBooks -> {
                        comics += Item(f.relPath, titleFromFileName(f.name), listOf(f), false)
                    }

                    ext in NOVEL_EXTENSIONS -> {
                        novels += Item(f.relPath, titleFromFileName(f.name), listOf(f), false)
                    }

                    ext in TEXT_EXTENSIONS -> {
                        if (baseOf(f.name) !in
                            NOTE_BASES
                        ) {
                            texts += Item(f.relPath, titleFromFileName(f.name), listOf(f), false)
                        }
                    }
                }
            }
            if (comics.isEmpty()) novels += texts

            var sidecar: FolderEntry? = null
            if (isChapterDir[top] != true) {
                sidecar =
                    (byDir[top] ?: emptyList<FolderEntry>())
                        .filter { baseOf(it.name) in SIDECAR_BASES && extensionOf(it.name) in SIDECAR_EXTENSIONS }
                        .sortedWith { a, b -> NaturalSort.compare(a.relPath, b.relPath) }
                        .firstOrNull()
            }

            build(top, top, LocalMedium.Comics, comics, sidecar)?.let { series += it }
            build(top, if (comics.isNotEmpty()) "$top (Novels)" else top, LocalMedium.Novel, novels, sidecar)?.let { series += it }
        }

        val planned = LinkedHashMap<String, PlannedChapter>()
        for (s in series) for (c in s.chapters) planned[c.sourceKey] = c
        val existingByKey = existing.associateBy { it.sourceKey }
        val listingSuspect = entries.isEmpty() && existing.isNotEmpty()

        fun failedBefore(c: PlannedChapter): Boolean {
            if (manual) return false
            val memo = skipped[c.sourceKey]
            return memo != null && memo.fingerprint == c.fingerprint
        }

        val toAdd = ArrayList<PlannedChapter>()
        val toUpdate = ArrayList<ChapterUpdate>()
        val toRestore = ArrayList<ExistingChapter>()
        val skippedFailed = ArrayList<PlannedChapter>()
        val newCandidates = ArrayList<PlannedChapter>()

        for (c in planned.values) {
            val e = existingByKey[c.sourceKey]
            when {
                e == null -> newCandidates += c
                e.fingerprint == c.fingerprint -> if (e.missing) toRestore += e
                failedBefore(c) -> skippedFailed += c
                else -> toUpdate += ChapterUpdate(e, c)
            }
        }

        val cannotJudge = truncated || listingSuspect
        val absent = ArrayList<ExistingChapter>()
        if (!cannotJudge) {
            for (e in existing) {
                if (planned.containsKey(e.sourceKey)) continue
                if (incompletePrefixes.any { underPrefix(e.sourceKey, it) }) continue
                absent += e
            }
        }

        val toRekey = ArrayList<ChapterRekey>()
        if (absent.isNotEmpty() && newCandidates.isNotEmpty()) {
            fun bucket(
                seriesId: String,
                fingerprint: String?,
            ) = "$seriesId#$fingerprint"
            val absentBy = LinkedHashMap<String, MutableList<ExistingChapter>>()
            val newBy = LinkedHashMap<String, MutableList<PlannedChapter>>()
            for (e in absent) {
                if (e.fingerprint == null) continue
                absentBy.getOrPut(bucket(e.seriesId, e.fingerprint)) { ArrayList() } += e
            }
            for (c in newCandidates) newBy.getOrPut(bucket(c.seriesId, c.fingerprint)) { ArrayList() } += c
            for ((key, from) in absentBy) {
                val to = newBy[key] ?: continue
                if (from.size != 1 || to.size != 1) continue
                toRekey += ChapterRekey(from.first(), to.first())
            }
        }
        val rekeyedFrom = toRekey.mapTo(HashSet()) { it.existing.id }
        val rekeyedTo = toRekey.mapTo(HashSet()) { it.planned.sourceKey }

        val toMarkMissing = absent.filter { !it.missing && it.id !in rekeyedFrom }
        for (c in newCandidates) {
            if (c.sourceKey in rekeyedTo) continue
            if (failedBefore(c)) skippedFailed += c else toAdd += c
        }

        return ScanPlan(series, toAdd, toUpdate, toRestore, toRekey, toMarkMissing, skippedFailed, listingSuspect)
    }
}
