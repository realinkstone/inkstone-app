package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceRuntime
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.sourceListing
import moe.boundless.data.sources.state.InstalledSourceStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Section 15 of the design, install half and `setSetting`: the gate, the download, the digest, the write and the engine. */
class DefaultSourceInstallerTest {
    private val runtime = FakeSourceRuntime()
    private val settingsStore = FakeSourceSettingsRepository()
    private val harness = InstallerHarness(settings = settingsStore, runtime = runtime)

    private fun success(outcome: Outcome<InstalledSource>): InstalledSource = assertIs<Outcome.Success<InstalledSource>>(outcome).value

    private fun failure(outcome: Outcome<*>): AppError = assertIs<Outcome.Failure>(outcome).error

    @Test
    fun `an install stores the listing and the downloaded code and returns the installed source`() =
        runTest {
            val listing = harness.publish("ext", hosts = listOf("example.com"))

            val installed = success(harness.installer.install(REPO, listing))

            assertEquals("ext", installed.id)
            assertEquals(listing.version, installed.version)
            assertEquals(listing.sha256, installed.sha256)
            assertEquals(listOf("example.com"), installed.hosts)
            assertEquals(SourceContentRating.Safe, installed.rating)
            assertEquals(installed, harness.installed("ext"))
            assertEquals(codeOf("ext"), harness.store.sourceCode("ext"))
        }

    @Test
    fun `the repository address is stored without its trailing slashes`() =
        runTest {
            val listing = harness.publish("ext")

            val installed = success(harness.installer.install("  $REPO//  ", listing))

            assertEquals(REPO, installed.repoUrl)
            assertEquals("$REPO/ext/index.js?v=${listing.sha256}", harness.requests.single().url)
        }

    @Test
    fun `a first install leaves the readers switches at their defaults`() =
        runTest {
            val installed = success(harness.installer.install(REPO, harness.publish("ext")))

            assertTrue(installed.enabled)
            assertEquals(false, installed.pinned)
            assertEquals(false, installed.alwaysIncognito)
            assertEquals(false, installed.allowAllHosts)
            assertNull(installed.ratingOverride)
            assertEquals(emptyList(), installed.pinnedFeedIds)
        }

    @Test
    fun `an install drops the sources loaded engine so the next call runs the new code`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))

            assertEquals(listOf("ext"), runtime.invalidated)
        }

    @Test
    fun `a restricted source is refused while restricted content is locked`() =
        runTest {
            val listing = harness.publish("adult", rating = SourceContentRating.Restricted)

            val error = failure(harness.installer.install(REPO, listing))

            assertEquals(
                AppError.Blocked("\"adult\" is a restricted-content source. Unlock restricted content in Settings first."),
                error,
            )
            assertEquals(emptyList(), harness.requests)
            assertNull(harness.installed("adult"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a restricted source installs once restricted content is unlocked`() =
        runTest {
            harness.unlocked = true

            val installed = success(harness.installer.install(REPO, harness.publish("adult", rating = SourceContentRating.Restricted)))

            assertEquals(SourceContentRating.Restricted, installed.rating)
        }

    @Test
    fun `a mature source never asks the gate`() =
        runTest {
            val installed = success(harness.installer.install(REPO, harness.publish("mature", rating = SourceContentRating.Mature)))

            assertEquals(SourceContentRating.Mature, installed.rating)
        }

    @Test
    fun `a failed download stores nothing and leaves the engine alone`() =
        runTest {
            val listing = sourceListing("ghost", sha256 = null)

            val error = failure(harness.installer.install(REPO, listing))

            assertEquals(AppError.Http(404, "Download of \"ghost\" returned HTTP 404."), error)
            assertNull(harness.installed("ghost"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a digest that does not match stores nothing and leaves the engine alone`() =
        runTest {
            val listing = harness.publish("ext").copy(sha256 = digestOf("something else"))

            val error = failure(harness.installer.install(REPO, listing))

            assertIs<AppError.Parse>(error)
            assertNull(harness.installed("ext"))
            assertNull(harness.store.sourceCode("ext"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a reinstall replaces the listing and the code and keeps what the reader set`() =
        runTest {
            harness.installer.install(REPO, harness.publish("a"))
            harness.installer.install(REPO, harness.publish("b"))
            harness.store.setEnabled("a", false)
            harness.store.setAlwaysIncognito("a", true)
            harness.store.setAllowAllHosts("a", true)
            harness.store.setRatingOverride("a", SourceContentRating.Mature)
            harness.store.toggleFeedPinned("a", "popular")

            val updated = success(harness.installer.install(REPO, harness.publish("a", version = "2.0.0")))

            assertEquals("2.0.0", updated.version)
            assertEquals(false, updated.enabled)
            assertEquals(true, updated.alwaysIncognito)
            assertEquals(true, updated.allowAllHosts)
            assertEquals(SourceContentRating.Mature, updated.ratingOverride)
            assertEquals(listOf("popular"), updated.pinnedFeedIds)
            assertEquals(codeOf("a", "2.0.0"), harness.store.sourceCode("a"))
        }

    @Test
    fun `a reinstall of a restricted source is refused again once it is locked`() =
        runTest {
            harness.unlocked = true
            harness.installer.install(REPO, harness.publish("adult", rating = SourceContentRating.Restricted))
            harness.unlocked = false

            val error = failure(harness.installer.install(REPO, harness.publish("adult", "2.0.0", rating = SourceContentRating.Restricted)))

            assertIs<AppError.Blocked>(error)
            assertEquals("1.0.0", harness.installed("adult")!!.version)
        }

    @Test
    fun `a store that cannot write is a storage failure and the engine is not reloaded`() =
        runTest {
            val inner = FakeInstalledSourceStore()
            val failing =
                object : InstalledSourceStore by inner {
                    override suspend fun upsert(
                        source: InstalledSource,
                        sourceCode: String,
                    ): Unit = throw IllegalStateException("disk is full")
                }
            val local = InstallerHarness(store = failing, runtime = runtime)

            val error = failure(local.installer.install(REPO, local.publish("ext")))

            assertIs<AppError.Storage>(error)
            assertEquals(emptyList(), runtime.invalidated)
            assertTrue(
                "disk is full" in
                    local.errorLog.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `an empty or invalid repository address is refused before any request`() =
        runTest {
            val listing = harness.publish("ext")

            assertEquals(AppError.InvalidInput("Enter a repo URL first."), failure(harness.installer.install("  /  ", listing)))
            assertEquals(
                AppError.InvalidInput("That doesn't look like a valid URL."),
                failure(harness.installer.install("not a url", listing)),
            )
            assertEquals(emptyList(), harness.requests)
        }

    @Test
    fun `installing the same source twice keeps one row`() =
        runTest {
            val listing = harness.publish("ext")

            harness.installer.install(REPO, listing)
            harness.installer.install(REPO, listing)

            assertNotNull(harness.installed("ext"))
            assertEquals(listOf("ext", "ext"), runtime.invalidated)
        }

    @Test
    fun `the download goes out as a get with the repository timeout and no body`() =
        runTest {
            harness.installer.install(REPO, harness.publish("ext"))

            val request: TransportRequest = harness.requests.single()
            assertEquals("GET", request.method)
            assertNull(request.body)
            assertEquals(15_000L, request.timeoutMillis)
        }

    @Test
    fun `a setting is stored and the engine is dropped so the next call sees it`() =
        runTest {
            val result = harness.installer.setSetting("ext", "serverUrl", "https://my-server.example")

            assertIs<Outcome.Success<Unit>>(result)
            assertEquals("https://my-server.example", settingsStore.get("ext", "serverUrl"))
            assertEquals(listOf("ext"), runtime.invalidated)
        }

    @Test
    fun `a refused setting stores nothing and leaves the engine alone`() =
        runTest {
            val locked = AppError.Storage("Secure storage is locked. Unlock the device and try again.")
            settingsStore.failure = locked

            val result = harness.installer.setSetting("ext", "password", "hunter2")

            assertEquals(Outcome.Failure(locked), result)
            assertNull(settingsStore.get("ext", "password"))
            assertEquals(emptyList(), runtime.invalidated)
        }

    @Test
    fun `a later setting only touches its own key`() =
        runTest {
            harness.installer.setSetting("ext", "username", "alice")
            harness.installer.setSetting("ext", "password", "hunter2")

            assertEquals(mapOf("username" to "alice", "password" to "hunter2"), settingsStore.all("ext"))
            assertEquals(listOf("ext", "ext"), runtime.invalidated)
        }
}
