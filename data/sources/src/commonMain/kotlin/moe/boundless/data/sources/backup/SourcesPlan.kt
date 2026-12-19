package moe.boundless.data.sources.backup

import moe.boundless.core.model.SavedRepo
import moe.boundless.data.sources.deriveRepoName
import moe.boundless.data.sources.isValidRepoUrl
import moe.boundless.data.sources.normalizeRepoUrl

/**
 * The key lookups of the sources section, in one place so the preview and the restore cannot disagree (backup design 6.4). A
 * record is counted once: to add, already here (a repeat in the file is already here from its second appearance), or unreadable.
 */
internal object SourcesPlan {
    /** The repositories of [file] that [saved] lacks, as they would be saved, and how many records were here already or unreadable. */
    fun repos(
        file: List<SavedRepo>,
        saved: List<SavedRepo>,
    ): RepoPlan {
        val known = saved.mapTo(HashSet()) { it.url }
        val toAdd = ArrayList<SavedRepo>()
        var present = 0
        var unreadable = 0
        for (record in file) {
            val url = normalizeRepoUrl(record.url)
            when {
                !isValidRepoUrl(url) -> unreadable++
                !known.add(url) -> present++
                else -> toAdd += SavedRepo(url = url, name = record.name.trim().ifEmpty { deriveRepoName(url) })
            }
        }
        return RepoPlan(toAdd, present, unreadable)
    }

    /** The ids of [file] to install: not in [installed], not blank and each once. */
    fun ids(
        file: List<String>,
        installed: Set<String>,
    ): IdPlan {
        val seen = HashSet<String>()
        val toInstall = ArrayList<String>()
        var present = 0
        var unreadable = 0
        for (id in file) {
            when {
                id.isBlank() -> unreadable++
                id in installed || !seen.add(id) -> present++
                else -> toInstall += id
            }
        }
        return IdPlan(toInstall, present, unreadable)
    }

    /** The saved repository URLs to search for a source: the file's own first, in the file's order, then the rest as saved. */
    fun searchOrder(
        file: List<SavedRepo>,
        saved: List<SavedRepo>,
    ): List<String> {
        val savedUrls = saved.mapTo(LinkedHashSet()) { it.url }
        val first = LinkedHashSet<String>()
        for (record in file) {
            val url = normalizeRepoUrl(record.url)
            if (url in savedUrls) first += url
        }
        return first.toList() + savedUrls.filter { it !in first }
    }
}

/** What [SourcesPlan.repos] decided. */
internal class RepoPlan(
    val toAdd: List<SavedRepo>,
    val present: Int,
    val unreadable: Int,
)

/** What [SourcesPlan.ids] decided. */
internal class IdPlan(
    val toInstall: List<String>,
    val present: Int,
    val unreadable: Int,
)
