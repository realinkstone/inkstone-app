package moe.boundless.data.testing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceSearchQuery
import moe.boundless.data.library.ReadState
import moe.boundless.data.sources.install.LaunchReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class FakesTest {
    @Test
    fun `installing through the fake puts the source in the installed list`() =
        runTest {
            val installed = FakeInstalledSourceRepository()
            val installer = FakeSourceInstaller(installed)

            installer.install("https://example.com/repo", testListing("a"))

            assertEquals(listOf("a"), installed.installed.first().map { it.id })
        }

    @Test
    fun `a restricted listing is refused while locked and allowed once unlocked`() =
        runTest {
            val installer = FakeSourceInstaller()
            val restricted = testListing("r", rating = SourceContentRating.Restricted)

            assertIs<Outcome.Failure>(installer.install("https://example.com/repo", restricted))
            installer.restrictedUnlocked = true

            assertIs<Outcome.Success<*>>(installer.install("https://example.com/repo", restricted))
        }

    @Test
    fun `removing through the fake takes the source out`() =
        runTest {
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a"), testInstalled("b")))

            FakeSourceInstaller(installed).remove("a")

            assertEquals(listOf("b"), installed.installed.first().map { it.id })
        }

    @Test
    fun `a reinstall keeps the readers switches`() =
        runTest {
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a", enabled = false)))

            FakeSourceInstaller(installed).install("https://example.com/repo", testListing("a", version = "2.0.0"))

            val source = installed.get("a")
            assertEquals("2.0.0", source?.version)
            assertEquals(false, source?.enabled)
        }

    @Test
    fun `pinned sources list first`() =
        runTest {
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a"), testInstalled("b")))

            installed.setPinned("b", true)

            assertEquals(listOf("b", "a"), installed.installed.first().map { it.id })
        }

    @Test
    fun `a pinned feed id goes first and a second toggle unpins it`() =
        runTest {
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a")))

            installed.toggleFeedPinned("a", "popular")
            installed.toggleFeedPinned("a", "latest")
            assertEquals(listOf("latest", "popular"), installed.get("a")?.pinnedFeedIds)
            installed.toggleFeedPinned("a", "latest")

            assertEquals(listOf("popular"), installed.get("a")?.pinnedFeedIds)
        }

    @Test
    fun `the runtime serves a registered client and refuses the rest`() =
        runTest {
            val runtime = FakeSourceRuntime()
            runtime.clients["a"] = FakeSourceClient("a")

            assertIs<Outcome.Success<*>>(runtime.clientFor("a"))
            val missing = runtime.clientFor("b")

            assertEquals(AppError.NotFound("b is not installed."), (missing as Outcome.Failure).error)
        }

    @Test
    fun `served pages come in order with a cursor until the last`() =
        runTest {
            val client = FakeSourceClient()
            client.servePages(listOf(listOf(testManga("1")), listOf(testManga("2")), listOf(testManga("3"))))

            val first = (client.search(SourceSearchQuery()) as Outcome.Success).value
            val second = (client.search(SourceSearchQuery(metadata = first.metadata)) as Outcome.Success).value
            val third = (client.search(SourceSearchQuery(metadata = second.metadata)) as Outcome.Success).value

            assertEquals(listOf("1"), first.results.map { it.mangaId })
            assertEquals(listOf("2"), second.results.map { it.mangaId })
            assertEquals(listOf("3"), third.results.map { it.mangaId })
            assertEquals(null, third.metadata)
            assertEquals(3, client.searches.size)
        }

    @Test
    fun `logging in marks the site and forgetting clears it`() =
        runTest {
            val sessions = FakeSourceSessions()

            sessions.logIn("https://site.example")
            assertTrue(sessions.hasSession("https://site.example").first())
            sessions.forget("https://site.example")

            assertEquals(false, sessions.hasSession("https://site.example").first())
        }

    @Test
    fun `a held install waits for its gate and then installs`() =
        runTest {
            val installed = FakeInstalledSourceRepository()
            val installer = FakeSourceInstaller(installed)
            val gate = CompletableDeferred<Unit>()
            installer.installGate = gate

            val call = async { installer.install("https://example.com/repo", testListing("a")) }
            runCurrent()

            assertEquals(1, installer.installs.size)
            assertFalse(call.isCompleted)
            assertEquals(emptyList(), installed.installed.first())
            gate.complete(Unit)
            assertIs<Outcome.Success<*>>(call.await())
            assertEquals(listOf("a"), installed.installed.first().map { it.id })
        }

    @Test
    fun `a held remove waits for its gate and then takes the source out`() =
        runTest {
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a")))
            val installer = FakeSourceInstaller(installed)
            val gate = CompletableDeferred<Unit>()
            installer.removeGate = gate

            val call = async { installer.remove("a") }
            runCurrent()

            assertEquals(listOf("a"), installer.removals)
            assertFalse(call.isCompleted)
            assertEquals(listOf("a"), installed.installed.first().map { it.id })
            gate.complete(Unit)
            assertIs<Outcome.Success<*>>(call.await())
            assertEquals(emptyList(), installed.installed.first())
        }

    @Test
    fun `removing through the fake also clears the settings of the source`() =
        runTest {
            val settings = FakeSourceSettingsRepository()
            settings.set("a", "token", "x")
            val installer = FakeSourceInstaller(FakeInstalledSourceRepository(listOf(testInstalled("a"))), settings)

            installer.remove("a")

            assertEquals(emptyMap(), settings.all("a"))
        }

    @Test
    fun `a refused removal keeps the source and its settings`() =
        runTest {
            val settings = FakeSourceSettingsRepository()
            settings.set("a", "token", "x")
            val installed = FakeInstalledSourceRepository(listOf(testInstalled("a")))
            val installer = FakeSourceInstaller(installed, settings)
            installer.removeFailure = AppError.Storage("locked")

            assertIs<Outcome.Failure>(installer.remove("a"))

            assertEquals(listOf("a"), installed.installed.first().map { it.id })
            assertEquals(mapOf("token" to "x"), settings.all("a"))
        }

    @Test
    fun `a held update check waits for its gate and then answers`() =
        runTest {
            val installer = FakeSourceInstaller()
            val gate = CompletableDeferred<Unit>()
            installer.checkForUpdateGate = gate

            val call = async { installer.checkForUpdate(testInstalled("a")) }
            runCurrent()

            assertEquals(listOf("a"), installer.updateChecks)
            assertFalse(call.isCompleted)
            gate.complete(Unit)
            assertEquals(installer.checkForUpdateResult, call.await())
        }

    @Test
    fun `a held sweep waits for its gate and then answers`() =
        runTest {
            val installer = FakeSourceInstaller()
            val gate = CompletableDeferred<Unit>()
            installer.sweepGate = gate

            val call = async { installer.checkForUpdates() }
            runCurrent()

            assertEquals(1, installer.sweeps)
            assertFalse(call.isCompleted)
            gate.complete(Unit)
            assertEquals(installer.sweepResult, call.await())
        }

    @Test
    fun `a held setting write waits for its gate and then lands in the settings store`() =
        runTest {
            val settings = FakeSourceSettingsRepository()
            val installer = FakeSourceInstaller(settings = settings)
            val gate = CompletableDeferred<Unit>()
            installer.settingGate = gate

            val call = async { installer.setSetting("a", "url", "https://x.example") }
            runCurrent()

            assertEquals(listOf(Triple("a", "url", "https://x.example")), installer.settingWrites)
            assertFalse(call.isCompleted)
            assertEquals(emptyMap(), settings.all("a"))
            gate.complete(Unit)
            assertIs<Outcome.Success<*>>(call.await())
            assertEquals(mapOf("url" to "https://x.example"), settings.all("a"))
        }

    @Test
    fun `a refused setting write is recorded and leaves the settings store alone`() =
        runTest {
            val settings = FakeSourceSettingsRepository()
            val installer = FakeSourceInstaller(settings = settings)
            installer.settingFailure = AppError.Storage("locked")

            assertIs<Outcome.Failure>(installer.setSetting("a", "url", "v"))

            assertEquals(1, installer.settingWrites.size)
            assertEquals(emptyMap(), settings.all("a"))
        }

    @Test
    fun `a held log in waits for its gate and then marks the site`() =
        runTest {
            val sessions = FakeSourceSessions()
            val gate = CompletableDeferred<Unit>()
            sessions.logInGate = gate

            val call = async { sessions.logIn("https://site.example") }
            runCurrent()

            assertEquals(listOf("https://site.example"), sessions.logIns)
            assertFalse(call.isCompleted)
            assertFalse(sessions.hasSession("https://site.example").first())
            gate.complete(Unit)
            assertEquals(Outcome.Success(true), call.await())
            assertTrue(sessions.hasSession("https://site.example").first())
        }

    @Test
    fun `a held forget waits for its gate and then clears the site`() =
        runTest {
            val sessions = FakeSourceSessions()
            sessions.markLoggedIn("https://site.example")
            val gate = CompletableDeferred<Unit>()
            sessions.forgetGate = gate

            val call = async { sessions.forget("https://site.example") }
            runCurrent()

            assertEquals(listOf("https://site.example"), sessions.forgets)
            assertFalse(call.isCompleted)
            assertTrue(sessions.hasSession("https://site.example").first())
            gate.complete(Unit)
            call.await()
            assertFalse(sessions.hasSession("https://site.example").first())
        }

    @Test
    fun `a held forget all waits for its gate and then clears every site`() =
        runTest {
            val sessions = FakeSourceSessions()
            sessions.markLoggedIn("https://site.example")
            val gate = CompletableDeferred<Unit>()
            sessions.forgetAllGate = gate

            val call = async { sessions.forgetAll() }
            runCurrent()

            assertEquals(1, sessions.forgetAllCalls)
            assertFalse(call.isCompleted)
            assertTrue(sessions.hasSession("https://site.example").first())
            gate.complete(Unit)
            call.await()
            assertFalse(sessions.hasSession("https://site.example").first())
        }

    @Test
    fun `a series with no marks has read nothing`() =
        runTest {
            val marks = FakeReadMarks()
            val series = SeriesRef("a", "1")

            assertEquals(ReadState.None, marks.observe(series).first())
            marks.set(series, ReadState(setOf("c1"), "c2"))

            assertEquals("c2", marks.observe(series).first().resumeChapterId)
        }

    @Test
    fun `unlocking everything signs in and lifts the restricted floor`() =
        runTest {
            val access = FakeContentAccess()

            access.unlockEverything()

            val rules = access.rules.first()
            assertTrue(rules.signedIn)
            assertTrue(rules.settings.unrestrictedUnlocked)
        }

    @Test
    fun `the recording tracer lists the spans in order`() {
        val tracer = RecordingTracer()

        tracer.begin("a").end()
        tracer.begin("b")

        assertEquals(listOf("a", "b"), tracer.begun)
        assertEquals(listOf("begin a", "end a", "begin b"), tracer.events)
    }

    @Test
    fun `a launch report stays until it is dismissed`() =
        runTest {
            val reports = FakeLaunchReports(LaunchReport(1, emptyMap()))

            assertEquals(LaunchReport(1, emptyMap()), reports.report.first())
            reports.dismiss()

            assertEquals(null, reports.report.first())
            assertEquals(1, reports.dismissals)
        }

    @Test
    fun `the preferences fake keeps the pending launch report`() =
        runTest {
            val preferences = FakeAppPreferences()

            preferences.setPendingLaunchReport("text")

            assertEquals("text", preferences.pendingLaunchReport.first())
        }
}
