package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.fakes.FakeInstalledSourceStore
import moe.boundless.data.sources.fakes.installedSource
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.test.assertIs

/**
 * Hands every call to [inner], counting the reads of one source and failing them with [failure] while it is set. A
 * double of its own because the shared fakes are frozen and none of them can refuse a read.
 */
internal class ObservedRepository(
    private val inner: InstalledSourceRepository,
) : InstalledSourceRepository by inner {
    var reads = 0
        private set

    var failure: Throwable? = null

    /** Makes the list of installed sources fail, so a policy that follows it falls back to reading the source. */
    var listFails = false

    /** The store's write count as the policy sees it; a test moves it as the real store does on a write. Null: the store cannot tell. */
    var stamp: Long? = null

    override val writeCount: Long? get() = stamp

    override val installed: Flow<List<InstalledSource>>
        get() = if (listFails) flow { throw IllegalStateException("the list failed") } else inner.installed

    override suspend fun get(id: String): InstalledSource? {
        reads++
        failure?.let { throw it }
        return inner.get(id)
    }
}

/** The real policy over an in memory store, with the pieces a test pokes at kept in reach. */
internal class PolicyRig {
    val store = FakeInstalledSourceStore()
    val repository = ObservedRepository(store)
    val errorLog = InMemoryErrorLog()
    val policy = InstalledSourceHostPolicy(installed = repository, errorLog = errorLog)

    /** Installs [id] with [hosts]; [allowAllHosts] is the reader's switch, which an install itself never sets. */
    suspend fun install(
        id: String = "ext",
        hosts: List<String> = emptyList(),
        allowAllHosts: Boolean = false,
        enabled: Boolean = true,
    ) {
        store.upsert(installedSource(id = id, hosts = hosts), "code")
        if (allowAllHosts) store.setAllowAllHosts(id, true)
        if (!enabled) store.setEnabled(id, false)
    }

    /** What an update to a new listing does: replaces [hosts] and keeps the reader's switches. */
    suspend fun update(
        id: String = "ext",
        hosts: List<String>,
    ) {
        store.upsert(installedSource(id = id, hosts = hosts, version = "2.0.0"), "code")
    }
}

/** The source id the rig installs by default. */
internal const val RIG_SOURCE_ID = "ext"

/** What the real policy says about [address] for the default source. */
internal suspend fun PolicyRig.access(address: String?): AddressAccess = policy.checkAddress(RIG_SOURCE_ID, address)

/** The parsed address of an [AddressAccess.Allowed] answer, failing the test on any other answer. */
internal suspend fun PolicyRig.allowedUrl(address: String) = assertIs<AddressAccess.Allowed>(access(address)).url

/** The parsed host of an [AddressAccess.NotAllowed] answer, failing the test on any other answer. */
internal suspend fun PolicyRig.refusedHost(address: String) = assertIs<AddressAccess.NotAllowed>(access(address)).url.host

/** Installs the default source with one declared host, `allowed.example`. */
internal suspend fun PolicyRig.installAllowed() = install(hosts = listOf("allowed.example"))
