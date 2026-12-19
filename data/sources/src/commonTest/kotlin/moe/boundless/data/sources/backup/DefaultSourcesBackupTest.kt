package moe.boundless.data.sources.backup

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.LogLevel
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.backup.SectionPreview
import moe.boundless.core.testing.InMemoryErrorLog
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DefaultSourcesBackupTest {
    private val one = "https://one.example.org/repo"
    private val two = "https://two.example.org/repo"

    private val repos = MemoryRepos()
    private val installedSources = MemoryInstalled()
    private val catalog = ScriptedCatalog()
    private val installer = RecordingInstaller(installedSources)
    private val errorLog = InMemoryErrorLog()
    private val backup = DefaultSourcesBackup(repos, installedSources, catalog, installer, errorLog)

    private fun repo(
        url: String,
        name: String = "",
    ) = SavedRepo(url, name)

    private fun <T> Outcome<T>.value(): T = assertIs<Outcome.Success<T>>(this).value

    @Test
    fun `a snapshot holds the saved repos and the installed ids`() =
        runTest {
            val saved = MemoryRepos(listOf(repo(one, "One"), repo(two, "Two")))
            installedSources.add(installedSource("b"))
            installedSources.add(installedSource("a"))

            val snapshot = DefaultSourcesBackup(saved, installedSources, catalog, installer, errorLog).snapshot().value()

            assertEquals(listOf(repo(one, "One"), repo(two, "Two")), snapshot.repos)
            assertEquals(listOf("b", "a"), snapshot.installedIds)
        }

    @Test
    fun `a snapshot of nothing is empty`() =
        runTest {
            val snapshot = backup.snapshot().value()

            assertTrue(snapshot.repos.isEmpty())
            assertTrue(snapshot.installedIds.isEmpty())
        }

    @Test
    fun `a store that cannot be read fails a snapshot with a storage error`() =
        runTest {
            installedSources.failRead = true

            val error = assertIs<Outcome.Failure>(backup.snapshot()).error

            assertIs<AppError.Storage>(error)
            assertEquals(LogLevel.Error, errorLog.entries.single().level)
        }

    @Test
    fun `repos are added once`() =
        runTest {
            val file = listOf(repo(one, "One"), repo(two, "Two"))

            assertEquals(2, backup.restoreRepos(file).value())
            assertEquals(0, backup.restoreRepos(file).value())

            assertEquals(file, repos.current())
            assertEquals(2, repos.saves.size)
        }

    @Test
    fun `a repo url is normalized and a blank name becomes the host`() =
        runTest {
            backup.restoreRepos(listOf(repo("  https://one.example.org/repo//  ", "  "), repo(two, " Two "))).value()

            assertEquals(listOf(repo(one, "one.example.org"), repo(two, "Two")), repos.current())
        }

    @Test
    fun `an invalid url is skipped and the rest are saved`() =
        runTest {
            val file = listOf(repo("not a url", "Bad"), repo("", "Empty"), repo("https://", "Hostless"), repo(one, "One"))

            assertEquals(1, backup.restoreRepos(file).value())

            assertEquals(listOf(repo(one, "One")), repos.current())
        }

    @Test
    fun `a repo that is saved already is left untouched`() =
        runTest {
            val saved = MemoryRepos(listOf(repo(one, "My name")))
            val backup = DefaultSourcesBackup(saved, installedSources, catalog, installer, errorLog)

            assertEquals(1, backup.restoreRepos(listOf(repo("$one/", "File name"), repo(two, "Two"))).value())

            assertEquals(listOf(repo(one, "My name"), repo(two, "Two")), saved.current())
            assertEquals(listOf(repo(two, "Two")), saved.saves)
        }

    @Test
    fun `a repo repeated in the file is saved once and the first name wins`() =
        runTest {
            assertEquals(1, backup.restoreRepos(listOf(repo(one, "First"), repo("$one/", "Second"))).value())

            assertEquals(listOf(repo(one, "First")), repos.current())
        }

    @Test
    fun `a refused save fails the repos with a storage error`() =
        runTest {
            repos.failSaveAfter = 1

            val error = assertIs<Outcome.Failure>(backup.restoreRepos(listOf(repo(one), repo(two)))).error

            assertIs<AppError.Storage>(error)
            // The first save stands and a second restore finishes the job.
            assertEquals(listOf(one), repos.current().map { it.url })
        }

    @Test
    fun `an install finds a source in the second repo`() =
        runTest {
            repos.save(repo(one))
            repos.save(repo(two))
            catalog.serve(one, "other")
            catalog.serve(two, "target")

            val counts = backup.install(listOf("target"))

            assertEquals(InstallCounts(installed = 1), counts)
            assertEquals(listOf(two), installer.installs.map { it.first })
            assertEquals(listOf(one, two), catalog.requested)
            assertEquals(listOf("target"), installedSources.ids())
        }

    @Test
    fun `one repo is fetched once for ten ids`() =
        runTest {
            repos.save(repo(one))
            val ids = (1..10).map { "s$it" }
            catalog.serve(one, *ids.toTypedArray())

            val counts = backup.install(ids)

            assertEquals(InstallCounts(installed = 10), counts)
            assertEquals(listOf(one), catalog.requested)
            assertEquals(ids, installer.installs.map { it.second.id })
        }

    @Test
    fun `a repo that is never needed is not fetched`() =
        runTest {
            repos.save(repo(one))
            repos.save(repo(two))
            catalog.serve(one, "a", "b")
            catalog.serve(two, "a", "b")

            backup.install(listOf("a", "b"))

            assertEquals(listOf(one), catalog.requested)
        }

    @Test
    fun `the repos of the file are searched before the others`() =
        runTest {
            repos.save(repo(one))
            repos.save(repo(two))
            catalog.serve(one, "a")
            catalog.serve(two, "a")

            backup.install(listOf("a"), fileRepos = listOf(repo("$two/"), repo("https://unsaved.example.org")))

            assertEquals(listOf(two), installer.installs.map { it.first })
            assertEquals(listOf(two), catalog.requested)
        }

    @Test
    fun `an id installed already is skipped without a fetch`() =
        runTest {
            repos.save(repo(one))
            installedSources.add(installedSource("have"))
            catalog.serve(one, "have", "new")

            val counts = backup.install(listOf("have", "new"))

            assertEquals(InstallCounts(installed = 1), counts)
            assertEquals(listOf("new"), installer.installs.map { it.second.id })
        }

    @Test
    fun `an id repeated or blank in the file is tried once or not at all`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a")

            val counts = backup.install(listOf("a", " ", "a", ""))

            assertEquals(InstallCounts(installed = 1), counts)
            assertEquals(1, installer.installs.size)
        }

    @Test
    fun `a refused restricted source is counted and the rest are installed`() =
        runTest {
            repos.save(repo(one))
            catalog.listings[one] =
                Outcome.Success(listOf(listing("a"), listing("adult", SourceContentRating.Restricted), listing("b")))

            val counts = backup.install(listOf("a", "adult", "b"))

            assertEquals(InstallCounts(installed = 2, refused = 1), counts)
            assertEquals(listOf("a", "b"), installedSources.ids())
        }

    @Test
    fun `a restricted source installs once restricted content is unlocked`() =
        runTest {
            repos.save(repo(one))
            catalog.listings[one] = Outcome.Success(listOf(listing("adult", SourceContentRating.Restricted)))
            installer.restrictedUnlocked = true

            assertEquals(InstallCounts(installed = 1), backup.install(listOf("adult")))
        }

    @Test
    fun `an id no repo lists is not found`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "other")

            val counts = backup.install(listOf("ghost", "other"))

            assertEquals(InstallCounts(installed = 1, notFound = 1), counts)
        }

    @Test
    fun `with no saved repo every id is not found`() =
        runTest {
            assertEquals(InstallCounts(notFound = 2), backup.install(listOf("a", "b")))
            assertTrue(installer.installs.isEmpty())
        }

    @Test
    fun `an id missing while a repo could not be read counts as failed`() =
        runTest {
            repos.save(repo(one))
            repos.save(repo(two))
            catalog.serve(two, "other")

            val counts = backup.install(listOf("ghost"))

            assertEquals(InstallCounts(failed = 1), counts)
            assertTrue(errorLog.entries.any { it.message.contains(one) })
        }

    @Test
    fun `a failed install is counted and the next one still runs`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a", "broken", "b")
            installer.failing += "broken"

            val counts = backup.install(listOf("a", "broken", "b"))

            assertEquals(InstallCounts(installed = 2, failed = 1), counts)
        }

    @Test
    fun `an install that throws is counted as failed`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a", "bug", "b")
            installer.throwing += "bug"

            val counts = backup.install(listOf("a", "bug", "b"))

            assertEquals(InstallCounts(installed = 2, failed = 1), counts)
        }

    @Test
    fun `a failed install does not try another repo that lists the id`() =
        runTest {
            repos.save(repo(one))
            repos.save(repo(two))
            catalog.serve(one, "a")
            catalog.serve(two, "a")
            installer.failing += "a"

            assertEquals(InstallCounts(failed = 1), backup.install(listOf("a")))
            assertEquals(listOf(one), installer.installs.map { it.first })
        }

    @Test
    fun `installing stops cleanly when the caller says it is no longer active`() =
        runTest {
            repos.save(repo(one))
            val ids = listOf("a", "b", "c", "d")
            catalog.serve(one, *ids.toTypedArray())
            val progress = mutableListOf<Int>()

            val counts = backup.install(ids, onProgress = { progress += it }, isActive = { installer.installs.size < 2 })

            assertEquals(InstallCounts(installed = 2), counts)
            assertEquals(listOf("a", "b"), installedSources.ids())
            assertEquals(listOf(1, 2), progress)
        }

    @Test
    fun `an install run that was stopped before it began does nothing`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a")

            assertEquals(InstallCounts(), backup.install(listOf("a"), isActive = { false }))
            assertTrue(catalog.requested.isEmpty())
        }

    @Test
    fun `cancelling the coroutine between installs is rethrown and stops the run`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a", "b", "c")
            val run = async { backup.install(listOf("a", "b", "c")) }
            installer.afterInstall = { if (installer.installs.size == 2) run.cancel() }

            assertFailsWith<CancellationException> { run.await() }

            assertEquals(2, installer.installs.size)
        }

    @Test
    fun `progress reports each id tried`() =
        runTest {
            repos.save(repo(one))
            catalog.serve(one, "a", "b")
            installedSources.add(installedSource("have"))
            val progress = mutableListOf<Int>()

            backup.install(listOf("have", "a", "ghost", "b"), onProgress = { progress += it })

            assertEquals(listOf(1, 2, 3), progress)
        }

    @Test
    fun `stores that cannot be read fail every wanted id`() =
        runTest {
            repos.failRead = true

            assertEquals(InstallCounts(failed = 2), backup.install(listOf("a", "b", "b")))
            assertTrue(installer.installs.isEmpty())
        }

    @Test
    fun `a preview counts what a restore then does`() =
        runTest {
            repos.save(repo(one, "One"))
            installedSources.add(installedSource("have"))
            catalog.serve(one, "a", "adult")
            catalog.listings[one] = Outcome.Success(listOf(listing("a"), listing("adult", SourceContentRating.Restricted)))
            val fileRepos = listOf(repo(one), repo(two, "Two"), repo("nope"), repo("$two/"))
            val ids = listOf("have", "a", "adult", "ghost", "", "a")
            catalog.serve(two, "ghost-not-here")

            val preview = backup.preview(fileRepos, ids).value()
            val added = backup.restoreRepos(fileRepos).value()
            val counts = backup.install(ids, fileRepos = fileRepos)

            assertEquals(SectionPreview(toAdd = 3, unchanged = 4, unreadable = 2, secondaryToAdd = 1), preview)
            assertEquals(preview.secondaryToAdd, added)
            assertEquals(preview.toAdd, counts.attempted)
            assertEquals(InstallCounts(installed = 1, notFound = 1, refused = 1), counts)
        }

    @Test
    fun `a preview after a restore has nothing left to add`() =
        runTest {
            val fileRepos = listOf(repo(one, "One"), repo(two, "Two"))
            catalog.serve(one, "a", "b")
            backup.restoreRepos(fileRepos)
            backup.install(listOf("a", "b"), fileRepos = fileRepos)

            val preview = backup.preview(fileRepos, listOf("a", "b")).value()

            assertEquals(SectionPreview(unchanged = 4), preview)
            assertTrue(!preview.hasChanges)
        }

    @Test
    fun `a preview writes and fetches nothing`() =
        runTest {
            backup.preview(listOf(repo(one)), listOf("a")).value()

            assertTrue(repos.saves.isEmpty())
            assertTrue(catalog.requested.isEmpty())
            assertTrue(installer.installs.isEmpty())
        }

    @Test
    fun `a store that cannot be read fails a preview with a storage error`() =
        runTest {
            repos.failRead = true

            assertIs<AppError.Storage>(assertIs<Outcome.Failure>(backup.preview(listOf(repo(one)), listOf("a"))).error)
        }
}
