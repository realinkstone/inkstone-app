package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.HostAccess
import kotlin.test.Test
import kotlin.test.assertEquals

/** The policy keeps a source while the store's write count stands still and reads it again the moment the count moves. */
class InstalledSourceHostPolicySnapshotTest {
    private val rig = PolicyRig()
    private val policy = rig.policy

    @Test
    fun `checks read memory while nothing was written`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.stamp = 1

            repeat(5) { assertEquals(HostAccess.Allowed, policy.check("ext", "allowed.example")) }
            assertEquals(HostAccess.HostNotAllowed, policy.check("ext", "other.example"))
            assertEquals(listOf("allowed.example"), policy.allowedHosts("ext"))

            assertEquals(1, rig.repository.reads)
        }

    @Test
    fun `a write applies to the very next request`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.stamp = 1
            assertEquals(HostAccess.HostNotAllowed, policy.check("ext", "other.example"))

            rig.update(hosts = listOf("other.example"))
            rig.repository.stamp = 2
            assertEquals(HostAccess.Allowed, policy.check("ext", "other.example"))

            rig.store.setAllowAllHosts("ext", true)
            rig.repository.stamp = 3
            assertEquals(null, policy.allowedHosts("ext"))

            rig.store.delete("ext")
            rig.repository.stamp = 4
            assertEquals(HostAccess.SourceNotInstalled, policy.check("ext", "other.example"))
        }

    @Test
    fun `a store that cannot count is read on every call`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))

            repeat(3) { assertEquals(HostAccess.Allowed, policy.check("ext", "allowed.example")) }
            assertEquals(3, rig.repository.reads)
        }
}
