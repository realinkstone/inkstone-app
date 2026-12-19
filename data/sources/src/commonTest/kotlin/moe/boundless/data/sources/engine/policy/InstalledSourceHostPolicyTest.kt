package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.test.runTest
import moe.boundless.data.sources.engine.HostAccess
import kotlin.test.Test
import kotlin.test.assertEquals

class InstalledSourceHostPolicyTest {
    private val rig = PolicyRig()

    private suspend fun check(
        host: String,
        sourceId: String = "ext",
    ) = rig.policy.check(sourceId, host)

    @Test
    fun `a host on the allowlist is allowed`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))

            assertEquals(HostAccess.Allowed, check("allowed.example"))
        }

    @Test
    fun `a host off the allowlist is refused`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))

            assertEquals(HostAccess.HostNotAllowed, check("blocked.example"))
        }

    @Test
    fun `a source that was never installed is not installed`() =
        runTest {
            assertEquals(HostAccess.SourceNotInstalled, check("allowed.example"))
        }

    @Test
    fun `a source removed after it was used is not installed`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            assertEquals(HostAccess.Allowed, check("allowed.example"))

            rig.store.delete("ext")

            assertEquals(HostAccess.SourceNotInstalled, check("allowed.example"))
        }

    @Test
    fun `a removed source is not installed even when it was unrestricted`() =
        runTest {
            rig.install(allowAllHosts = true)
            rig.store.delete("ext")

            assertEquals(HostAccess.SourceNotInstalled, check("any.example"))
        }

    @Test
    fun `a source reinstalled after a removal is judged by its new listing`() =
        runTest {
            rig.install(hosts = listOf("old.example"))
            rig.store.delete("ext")
            rig.install(hosts = listOf("new.example"))

            assertEquals(HostAccess.Allowed, check("new.example"))
            assertEquals(HostAccess.HostNotAllowed, check("old.example"))
        }

    @Test
    fun `a source with no declared hosts is unrestricted`() =
        runTest {
            rig.install(hosts = emptyList())

            assertEquals(HostAccess.Allowed, check("any.example"))
            assertEquals(HostAccess.Allowed, check("another.example"))
        }

    @Test
    fun `allow all hosts overrides a declared allowlist`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"), allowAllHosts = true)

            assertEquals(HostAccess.Allowed, check("blocked.example"))
        }

    @Test
    fun `allow all hosts switched on applies to the very next call`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            assertEquals(HostAccess.HostNotAllowed, check("blocked.example"))

            rig.store.setAllowAllHosts("ext", true)

            assertEquals(HostAccess.Allowed, check("blocked.example"))
        }

    @Test
    fun `allow all hosts switched off applies to the very next call`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"), allowAllHosts = true)
            assertEquals(HostAccess.Allowed, check("blocked.example"))

            rig.store.setAllowAllHosts("ext", false)

            assertEquals(HostAccess.HostNotAllowed, check("blocked.example"))
            assertEquals(HostAccess.Allowed, check("allowed.example"))
        }

    @Test
    fun `an update that narrows the hosts applies to the very next call`() =
        runTest {
            rig.install(hosts = listOf("one.example", "two.example"))
            assertEquals(HostAccess.Allowed, check("two.example"))

            rig.update(hosts = listOf("one.example"))

            assertEquals(HostAccess.HostNotAllowed, check("two.example"))
            assertEquals(HostAccess.Allowed, check("one.example"))
        }

    @Test
    fun `an update that widens the hosts applies to the very next call`() =
        runTest {
            rig.install(hosts = listOf("one.example"))
            assertEquals(HostAccess.HostNotAllowed, check("two.example"))

            rig.update(hosts = listOf("one.example", "two.example"))

            assertEquals(HostAccess.Allowed, check("two.example"))
        }

    @Test
    fun `an update that declares no hosts makes the source unrestricted at once`() =
        runTest {
            rig.install(hosts = listOf("one.example"))
            assertEquals(HostAccess.HostNotAllowed, check("other.example"))

            rig.update(hosts = emptyList())

            assertEquals(HostAccess.Allowed, check("other.example"))
        }

    @Test
    fun `an update keeps the allow all switch the reader chose`() =
        runTest {
            rig.install(hosts = listOf("one.example"), allowAllHosts = true)

            rig.update(hosts = listOf("two.example"))

            assertEquals(HostAccess.Allowed, check("blocked.example"))
        }

    @Test
    fun `every call reads the source again`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))

            check("allowed.example")
            check("allowed.example")
            check("blocked.example")

            assertEquals(3, rig.repository.reads)
        }

    @Test
    fun `an exact entry matches that host only`() =
        runTest {
            rig.install(hosts = listOf("example.com"))

            assertEquals(HostAccess.Allowed, check("example.com"))
            assertEquals(HostAccess.HostNotAllowed, check("other.com"))
            assertEquals(HostAccess.HostNotAllowed, check("api.example.com"))
        }

    @Test
    fun `a wildcard entry matches a subdomain at any depth`() =
        runTest {
            rig.install(hosts = listOf("*.example.com"))

            assertEquals(HostAccess.Allowed, check("api.example.com"))
            assertEquals(HostAccess.Allowed, check("a.b.example.com"))
        }

    @Test
    fun `a wildcard entry does not match the bare domain`() =
        runTest {
            rig.install(hosts = listOf("*.example.com"))

            assertEquals(HostAccess.HostNotAllowed, check("example.com"))
        }

    @Test
    fun `a wildcard entry is not fooled by a shared suffix`() =
        runTest {
            rig.install(hosts = listOf("*.example.com"))

            assertEquals(HostAccess.HostNotAllowed, check("evilexample.com"))
            assertEquals(HostAccess.HostNotAllowed, check("example.com.evil.example"))
        }

    @Test
    fun `a bare domain and its wildcard together cover both`() =
        runTest {
            rig.install(hosts = listOf("boundless.moe", "*.boundless.moe"))

            assertEquals(HostAccess.Allowed, check("boundless.moe"))
            assertEquals(HostAccess.Allowed, check("cdn.boundless.moe"))
            assertEquals(HostAccess.HostNotAllowed, check("evil.example"))
        }

    @Test
    fun `an entry in capitals matches a lower case host`() =
        runTest {
            rig.install(hosts = listOf("Example.COM", "*.CDN.Example.com"))

            assertEquals(HostAccess.Allowed, check("example.com"))
            assertEquals(HostAccess.Allowed, check("img.cdn.example.com"))
        }

    @Test
    fun `a host in capitals matches a lower case entry`() =
        runTest {
            rig.install(hosts = listOf("example.com", "*.cdn.example.com"))

            assertEquals(HostAccess.Allowed, check("EXAMPLE.com"))
            assertEquals(HostAccess.Allowed, check("IMG.CDN.example.COM"))
        }

    @Test
    fun `any entry of the list may be the one that matches`() =
        runTest {
            rig.install(hosts = listOf("one.example", "two.example", "*.three.example"))

            assertEquals(HostAccess.Allowed, check("two.example"))
            assertEquals(HostAccess.Allowed, check("www.three.example"))
        }

    @Test
    fun `each source is judged by its own allowlist`() =
        runTest {
            rig.install(id = "a", hosts = listOf("a.example"))
            rig.install(id = "b", hosts = listOf("b.example"))

            assertEquals(HostAccess.Allowed, check("a.example", sourceId = "a"))
            assertEquals(HostAccess.HostNotAllowed, check("b.example", sourceId = "a"))
            assertEquals(HostAccess.Allowed, check("b.example", sourceId = "b"))
            assertEquals(HostAccess.HostNotAllowed, check("a.example", sourceId = "b"))
        }

    @Test
    fun `removing one source leaves another judged by its list`() =
        runTest {
            rig.install(id = "a", hosts = listOf("a.example"))
            rig.install(id = "b", hosts = listOf("b.example"))

            rig.store.delete("a")

            assertEquals(HostAccess.SourceNotInstalled, check("a.example", sourceId = "a"))
            assertEquals(HostAccess.Allowed, check("b.example", sourceId = "b"))
        }

    @Test
    fun `a source the reader switched off keeps its allowlist`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"), enabled = false)

            assertEquals(HostAccess.Allowed, check("allowed.example"))
            assertEquals(HostAccess.HostNotAllowed, check("blocked.example"))
        }

    @Test
    fun `a blank host is never allowed`() =
        runTest {
            rig.install(hosts = emptyList(), allowAllHosts = true)

            assertEquals(HostAccess.HostNotAllowed, check(""))
            assertEquals(HostAccess.HostNotAllowed, check("  "))
        }

    @Test
    fun `a blank host for a removed source is still not installed`() =
        runTest {
            assertEquals(HostAccess.SourceNotInstalled, check(""))
        }
}
