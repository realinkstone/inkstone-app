package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.CancellationException
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.isHostAllowed
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostPolicy
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.concurrent.Volatile

/**
 * The [HostPolicy] behind every source's network, web view and verification access: the one place a source's `hosts`
 * allowlist is enforced.
 *
 * A source read from [installed] is kept with the store's [InstalledSourceRepository.writeCount] at the time of the read, and used
 * while the count has not moved, so a request reads memory and not SQLite. The count moves on every write before the write returns,
 * so a reader's change (a source switched to allow all hosts, an update that narrows `hosts`, an uninstall) applies to the very next
 * request. A store that cannot count is read on every call. A source that is not installed is [HostAccess.SourceNotInstalled].
 * Otherwise the answer is `isHostAllowed`: an empty list or allow all is unrestricted, and entries match case insensitively, a `*.`
 * entry only on a real subdomain. A blank host is never allowed, whatever the list says, because it names no destination.
 *
 * The allowlist is the only check a source's network access has, so a read that fails is a refusal and never an
 * answer from memory: the host is [HostAccess.HostNotAllowed] and a warning says why.
 */
internal class InstalledSourceHostPolicy(
    private val installed: InstalledSourceRepository,
    private val errorLog: ErrorLog,
) : HostPolicy {
    private class Kept(
        val stamp: Long,
        val source: InstalledSource?,
    )

    /** Replaced whole, never changed in place, so a read needs no lock; two racing writes may lose an entry, which is read again. */
    @Volatile private var kept: Map<String, Kept> = emptyMap()

    private suspend fun source(id: String): InstalledSource? {
        val stamp = installed.writeCount ?: return installed.get(id)
        kept[id]?.let { if (it.stamp == stamp) return it.source }
        val read = installed.get(id)
        // A built in source (a server) is not in the store, so its changes do not move the count: never kept.
        if (read?.builtIn != true) kept = kept + (id to Kept(stamp, read))
        return read
    }

    override suspend fun check(
        sourceId: String,
        host: String,
    ): HostAccess {
        val source =
            try {
                source(sourceId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                errorLog.record(
                    "Extension \"$sourceId\" could not be checked against its allowed hosts: ${failure.message ?: "unknown error"}",
                    LogLevel.Warning,
                )
                return HostAccess.HostNotAllowed
            } ?: return HostAccess.SourceNotInstalled
        val allowed = host.isNotBlank() && isHostAllowed(source.hosts, source.allowAllHosts, host)
        return if (allowed) HostAccess.Allowed else HostAccess.HostNotAllowed
    }

    override suspend fun allowedHosts(sourceId: String): List<String>? {
        val source =
            try {
                source(sourceId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (
                @Suppress("TooGenericExceptionCaught") failure: Exception,
            ) {
                return emptyList()
            } ?: return emptyList()
        return if (source.allowAllHosts || source.hosts.isEmpty()) null else source.hosts
    }
}
