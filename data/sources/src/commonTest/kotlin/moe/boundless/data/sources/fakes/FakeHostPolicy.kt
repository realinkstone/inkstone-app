package moe.boundless.data.sources.fakes

import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.HostPolicy

/** A [HostPolicy] driven by [decide]. The default allows everything. */
internal class FakeHostPolicy(
    private val decide: (sourceId: String, host: String) -> HostAccess = { _, _ -> HostAccess.Allowed },
) : HostPolicy {
    /** What [allowedHosts] answers. */
    var allowedHostList: List<String>? = null
    val asked = mutableListOf<Pair<String, String>>()

    override suspend fun check(
        sourceId: String,
        host: String,
    ): HostAccess {
        asked += sourceId to host
        return decide(sourceId, host)
    }

    override suspend fun allowedHosts(sourceId: String): List<String>? = allowedHostList
}
