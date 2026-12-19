package moe.boundless.data.testing

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.data.sources.backup.InstallCounts
import moe.boundless.data.sources.backup.SourcesBackup
import moe.boundless.data.sources.backup.SourcesSnapshot
import moe.boundless.data.sources.deriveRepoName
import moe.boundless.data.sources.isValidRepoUrl
import moe.boundless.data.sources.normalizeRepoUrl

/**
 * The sources half of a backup in memory, following the rules of the real port (backup design 6.3), so a feature test can
 * restore and export without a database, a repository or an installer. An install ends as [results] says and defaults to
 * installed; the ones that end installed join the installed ids.
 */
public class FakeSourcesBackup(
    initialRepos: List<SavedRepo> = emptyList(),
    initialInstalled: List<String> = emptyList(),
) : SourcesBackup {
    /** How an install of one id can end. */
    public enum class InstallResult {
        /** The source is installed. */
        Installed,

        /** No repository lists the id. */
        NotFound,

        /** The installer refused the source on purpose. */
        Refused,

        /** The install broke. */
        Failed,
    }

    private var repos: List<SavedRepo> = initialRepos
    private var installed: List<String> = initialInstalled

    /** When set, every call that reads or writes fails with this error and changes nothing. An install counts every id as failed. */
    public var failWith: AppError? = null

    /** How the install of an id ends. An id with no entry is installed. */
    public val results: MutableMap<String, InstallResult> = mutableMapOf()

    /** The ids an install tried, in order. */
    public val attempts: MutableList<String> = mutableListOf()

    /** The saved repositories now, oldest first. */
    public val savedRepos: List<SavedRepo> get() = repos

    /** The installed ids now, oldest first. */
    public val installedIds: List<String> get() = installed

    override suspend fun snapshot(): Outcome<SourcesSnapshot> {
        failWith?.let { return Outcome.Failure(it) }
        return Outcome.Success(SourcesSnapshot(repos, installed))
    }

    override suspend fun preview(
        repos: List<SavedRepo>,
        ids: List<String>,
    ): Outcome<SectionPreview> {
        failWith?.let { return Outcome.Failure(it) }
        val repoPlan = planRepos(repos)
        val idPlan = planIds(ids)
        return Outcome.Success(
            SectionPreview(
                toAdd = idPlan.toInstall.size,
                unchanged = repoPlan.present + idPlan.present,
                unreadable = repoPlan.unreadable + idPlan.unreadable,
                secondaryToAdd = repoPlan.toAdd.size,
            ),
        )
    }

    override suspend fun restoreRepos(repos: List<SavedRepo>): Outcome<Int> {
        failWith?.let { return Outcome.Failure(it) }
        val plan = planRepos(repos)
        this.repos = this.repos + plan.toAdd
        return Outcome.Success(plan.toAdd.size)
    }

    override suspend fun install(
        ids: List<String>,
        onProgress: (done: Int) -> Unit,
        isActive: () -> Boolean,
        fileRepos: List<SavedRepo>,
    ): InstallCounts {
        val toInstall = planIds(ids).toInstall
        failWith?.let { return InstallCounts(failed = toInstall.size) }
        var counts = InstallCounts()
        for ((index, id) in toInstall.withIndex()) {
            if (!isActive()) break
            attempts += id
            counts =
                when (results[id] ?: InstallResult.Installed) {
                    InstallResult.Installed -> {
                        installed = installed + id
                        counts.copy(installed = counts.installed + 1)
                    }

                    InstallResult.NotFound -> {
                        counts.copy(notFound = counts.notFound + 1)
                    }

                    InstallResult.Refused -> {
                        counts.copy(refused = counts.refused + 1)
                    }

                    InstallResult.Failed -> {
                        counts.copy(failed = counts.failed + 1)
                    }
                }
            onProgress(index + 1)
        }
        return counts
    }

    private class RepoPlan(
        val toAdd: List<SavedRepo>,
        val present: Int,
        val unreadable: Int,
    )

    private class IdPlan(
        val toInstall: List<String>,
        val present: Int,
        val unreadable: Int,
    )

    private fun planRepos(file: List<SavedRepo>): RepoPlan {
        val known = repos.mapTo(HashSet()) { it.url }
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

    private fun planIds(file: List<String>): IdPlan {
        val here = installed.toHashSet()
        val seen = HashSet<String>()
        val toInstall = ArrayList<String>()
        var present = 0
        var unreadable = 0
        for (id in file) {
            when {
                id.isBlank() -> unreadable++
                id in here || !seen.add(id) -> present++
                else -> toInstall += id
            }
        }
        return IdPlan(toInstall, present, unreadable)
    }
}
