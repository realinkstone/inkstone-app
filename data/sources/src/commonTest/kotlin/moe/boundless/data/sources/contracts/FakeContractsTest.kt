package moe.boundless.data.sources.contracts

import moe.boundless.data.sources.fakes.FakeChallengeSessionStore
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.FakeSourceSettingsRepository
import moe.boundless.data.sources.fakes.FakeSourceStateStore
import moe.boundless.data.sources.state.InstalledSourceStore
import moe.boundless.data.sources.state.SourceSettingsRepository
import moe.boundless.data.sources.state.SourceStateStore
import moe.boundless.data.sources.webview.ChallengeSession
import moe.boundless.data.sources.webview.ChallengeSessionStore

/** The fakes obey the same contracts as the real stores, so a test built on a fake describes real behaviour. */
class FakeSourceStateStoreTest : SourceStateStoreContract() {
    override fun newStore(): SourceStateStore = FakeSourceStateStore()
}

class FakeSourceSettingsRepositoryTest : SourceSettingsRepositoryContract() {
    override fun newRepository(secure: Map<String, Set<String>>): SourceSettingsRepository = FakeSourceSettingsRepository()
}

class FakeInstalledSourceStoreTest : InstalledSourceStoreContract() {
    override fun newStore(): InstalledSourceStore = FakeInstalledSourceStore()
}

class FakeChallengeSessionStoreTest : ChallengeSessionStoreContract() {
    override fun newStore(now: () -> Long): ChallengeSessionStore = FakeChallengeSessionStore(now)

    // The fake persists nothing, so a relaunch finds nothing. The SQL store's own test makes the real case.
    override fun reopenWithoutCookies(
        now: () -> Long,
        saved: List<ChallengeSession>,
    ): ChallengeSessionStore = FakeChallengeSessionStore(now)
}
