package moe.boundless.data.sources.engine.policy

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.LogLevel
import moe.boundless.core.testing.InMemoryErrorLog
import moe.boundless.data.sources.engine.AddressAccess
import moe.boundless.data.sources.engine.HostAccess
import moe.boundless.data.sources.engine.checkAddress
import moe.boundless.data.sources.engine.verifiedChallengeOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A read that fails is a refusal: the allowlist is the only check a source's network has, so it never guesses. */
class InstalledSourceHostPolicyFailureTest {
    private val rig = PolicyRig()

    @Test
    fun `a read that fails refuses the host`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.failure = IllegalStateException("database is locked")

            assertEquals(HostAccess.HostNotAllowed, rig.policy.check("ext", "allowed.example"))
        }

    @Test
    fun `a read that fails records a warning that names the source and the cause`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.failure = IllegalStateException("database is locked")

            rig.policy.check("ext", "allowed.example")

            val entry = rig.errorLog.entries.single()
            assertEquals(LogLevel.Warning, entry.level)
            assertTrue("ext" in entry.message)
            assertTrue("database is locked" in entry.message)
        }

    @Test
    fun `a read that fails without a message still records a warning`() =
        runTest {
            rig.repository.failure = IllegalStateException()

            rig.policy.check("ext", "allowed.example")

            assertTrue(
                "unknown error" in
                    rig.errorLog.entries
                        .single()
                        .message,
            )
        }

    @Test
    fun `a read that fails does not fall back to the last answer`() =
        runTest {
            rig.install(hosts = emptyList(), allowAllHosts = true)
            assertEquals(HostAccess.Allowed, rig.policy.check("ext", "any.example"))

            rig.repository.failure = IllegalStateException("database is locked")

            assertEquals(HostAccess.HostNotAllowed, rig.policy.check("ext", "any.example"))
        }

    @Test
    fun `the policy answers again once the read works`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.failure = IllegalStateException("database is locked")
            rig.policy.check("ext", "allowed.example")

            rig.repository.failure = null

            assertEquals(HostAccess.Allowed, rig.policy.check("ext", "allowed.example"))
        }

    @Test
    fun `an address is refused while the read fails`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.failure = IllegalStateException("database is locked")

            assertIs<AddressAccess.NotAllowed>(rig.policy.checkAddress("ext", "https://allowed.example/"))
        }

    @Test
    fun `a challenge origin is dropped while the read fails`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))
            rig.repository.failure = IllegalStateException("database is locked")

            assertNull(rig.policy.verifiedChallengeOrigin("ext", "https://allowed.example"))
        }

    @Test
    fun `cancellation during the read is not swallowed`() =
        runTest {
            rig.repository.failure = CancellationException("scope closed")

            assertFailsWith<CancellationException> { rig.policy.check("ext", "allowed.example") }
            assertEquals(emptyList(), rig.errorLog.entries)
        }

    @Test
    fun `a source that is not installed records nothing`() =
        runTest {
            val log = InMemoryErrorLog()
            val quiet = InstalledSourceHostPolicy(installed = rig.repository, errorLog = log)

            assertEquals(HostAccess.SourceNotInstalled, quiet.check("ext", "allowed.example"))
            assertEquals(emptyList(), log.entries)
        }

    @Test
    fun `an answer that is not a failure records nothing`() =
        runTest {
            rig.install(hosts = listOf("allowed.example"))

            rig.policy.check("ext", "allowed.example")
            rig.policy.check("ext", "blocked.example")

            assertEquals(emptyList(), rig.errorLog.entries)
        }
}
