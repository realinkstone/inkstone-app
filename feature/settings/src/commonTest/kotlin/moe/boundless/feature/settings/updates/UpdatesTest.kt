package moe.boundless.feature.settings.updates

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateAsset
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.data.testing.FakeUpdatePreferences
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class Releases(
    private val answer: Outcome<TransportResponse>,
) : HttpTransport {
    var seen: TransportRequest? = null
    var calls = 0

    override suspend fun execute(request: TransportRequest): Outcome<TransportResponse> {
        seen = request
        calls++
        return answer
    }

    override fun recycleConnections() = Unit
}

private fun json(
    status: Int,
    body: String,
) = Outcome.Success(TransportResponse(status, emptyMap(), body.encodeToByteArray()))

class GithubReleaseCheckerTest {
    private fun checker(answer: Outcome<TransportResponse>) = GithubReleaseChecker(Releases(answer), "Boundless/3.4.0")

    @Test
    fun `a newer release is available with its page`() =
        runTest {
            val result =
                checker(
                    json(200, """{"tag_name":"release-v3.5.0","html_url":"https://github.com/x/y/releases/tag/release-v3.5.0"}"""),
                ).check("3.4.0")

            assertEquals(AppUpdateStatus.Available, result.status)
            assertEquals(UpdateInfo("3.5.0", "https://github.com/x/y/releases/tag/release-v3.5.0"), result.update)
        }

    @Test
    fun `the files attached to the release are read`() =
        runTest {
            val body =
                """{"tag_name":"v3.5.0","assets":[
                    {"name":"boundless-v3.5.0-arm64.apk","browser_download_url":"https://x/arm64.apk","size":54},
                    {"name":"no-address"},
                    {"name":"SHA256SUMS.txt","browser_download_url":"https://x/sums","size":7}]}"""
            val assets =
                checker(json(200, body))
                    .check("3.4.0")
                    .update
                    ?.assets
                    .orEmpty()

            assertEquals(
                listOf(
                    UpdateAsset("boundless-v3.5.0-arm64.apk", "https://x/arm64.apk", 54L),
                    UpdateAsset("SHA256SUMS.txt", "https://x/sums", 7L),
                ),
                assets,
            )
        }

    @Test
    fun `the same or an older release is up to date`() =
        runTest {
            assertEquals(UpdateCheckResult.UpToDate, checker(json(200, """{"tag_name":"v3.4.0"}""")).check("3.4.0"))
            assertEquals(UpdateCheckResult.UpToDate, checker(json(200, """{"tag_name":"v3.3.0"}""")).check("3.4.0"))
        }

    @Test
    fun `a release with no page falls back to the releases page`() =
        runTest {
            val result = checker(json(200, """{"tag_name":"v9.0.0"}""")).check("3.4.0")
            assertEquals(GithubReleaseChecker.RELEASES_URL, result.update?.releaseUrl)
        }

    @Test
    fun `anything that cannot be read is a failure`() =
        runTest {
            assertEquals(UpdateCheckResult.Failed, checker(json(404, "{}")).check("3.4.0"))
            assertEquals(UpdateCheckResult.Failed, checker(json(200, "not json")).check("3.4.0"))
            assertEquals(UpdateCheckResult.Failed, checker(json(200, "[1]")).check("3.4.0"))
            assertEquals(UpdateCheckResult.Failed, checker(json(200, """{"name":"x"}""")).check("3.4.0"))
            assertEquals(UpdateCheckResult.Failed, checker(Outcome.Failure(AppError.Network("offline"))).check("3.4.0"))
            assertEquals(UpdateCheckResult.Failed, checker(json(200, """{"tag_name":"v9.0.0"}""")).check(""))
        }

    @Test
    fun `the request names the user agent and asks for the github media type`() =
        runTest {
            val transport = Releases(json(200, """{"tag_name":"v3.4.0"}"""))
            GithubReleaseChecker(transport, "Boundless/3.4.0").check("3.4.0")

            val sent = transport.seen
            assertEquals(GithubReleaseChecker.LATEST_URL, sent?.url)
            assertEquals("Boundless/3.4.0", sent?.headers?.get("User-Agent"))
            assertEquals("application/vnd.github+json", sent?.headers?.get("Accept"))
            assertEquals(10_000L, sent?.timeoutMillis)
        }
}

class AppUpdatesViewModelTest {
    private class Scripted(
        var result: UpdateCheckResult,
    ) : ReleaseChecker {
        var calls = 0

        override suspend fun check(currentVersion: String): UpdateCheckResult {
            calls++
            return result
        }
    }

    private val newer = UpdateCheckResult(AppUpdateStatus.Available, UpdateInfo("3.5.0", "https://example/r"))

    private fun make(
        checker: Scripted,
        prefs: FakeUpdatePreferences,
        dispatcher: kotlinx.coroutines.test.TestDispatcher,
        store: ViewModelStore,
    ): AppUpdatesViewModel {
        val center = UpdateCenter(checker, prefs, TestDispatcherProvider(dispatcher))
        val factory = viewModelFactory { addInitializer(AppUpdatesViewModel::class) { AppUpdatesViewModel(center) } }
        return ViewModelProvider.create(store, factory)[AppUpdatesViewModel::class]
    }

    @Test
    fun `the launch check shows a banner for a newer release and runs once`() =
        runSettingsScreenTest { dispatcher ->
            val checker = Scripted(newer)
            val store = ViewModelStore()
            val vm = make(checker, FakeUpdatePreferences(), dispatcher, store)

            vm.onEvent(AppUpdatesEvent.CheckAtLaunch("3.4.0"))
            vm.onEvent(AppUpdatesEvent.CheckAtLaunch("3.4.0"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, checker.calls)
            assertEquals(
                "3.5.0",
                vm.state.value.banner
                    ?.version,
            )
            assertEquals(
                "3.5.0",
                vm.state.value.available
                    ?.version,
            )
            store.clear()
        }

    @Test
    fun `dismissing the banner keeps the update for the About row`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(Scripted(newer), FakeUpdatePreferences(), dispatcher, store)
            vm.onEvent(AppUpdatesEvent.CheckAtLaunch("3.4.0"))
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(AppUpdatesEvent.DismissBanner)
            dispatcher.scheduler.advanceUntilIdle()

            assertNull(vm.state.value.banner)
            assertEquals(
                "3.5.0",
                vm.state.value.available
                    ?.version,
            )
            store.clear()
        }

    @Test
    fun `a newer release than the dismissed one brings the banner back`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(Scripted(newer), FakeUpdatePreferences(dismissed = "3.4.5"), dispatcher, store)
            vm.onEvent(AppUpdatesEvent.CheckAtLaunch("3.4.0"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(
                "3.5.0",
                vm.state.value.banner
                    ?.version,
            )
            store.clear()
        }

    @Test
    fun `a check the reader asks for reports its outcome once`() =
        runSettingsScreenTest { dispatcher ->
            val checker = Scripted(UpdateCheckResult.UpToDate)
            val store = ViewModelStore()
            val vm = make(checker, FakeUpdatePreferences(), dispatcher, store)

            vm.onEvent(AppUpdatesEvent.CheckNow("3.4.0"))
            assertTrue(vm.state.value.checking)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(UpdateOutcome.UpToDate, vm.state.value.outcome)
            assertEquals(false, vm.state.value.checking)

            vm.onEvent(AppUpdatesEvent.OutcomeShown)
            assertNull(vm.state.value.outcome)

            checker.result = newer
            vm.onEvent(AppUpdatesEvent.CheckNow("3.4.0"))
            dispatcher.scheduler.advanceUntilIdle()
            assertIs<UpdateOutcome.Available>(vm.state.value.outcome)

            checker.result = UpdateCheckResult.Failed
            vm.onEvent(AppUpdatesEvent.CheckNow("3.4.0"))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(UpdateOutcome.Failed, vm.state.value.outcome)
            store.clear()
        }
}
