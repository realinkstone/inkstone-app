package moe.boundless.core.model

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HostAllowlistTest {
    @Test
    fun `an exact hostname matches itself only`() {
        assertTrue(hostMatchesPattern("example.com", "example.com"))
        assertFalse(hostMatchesPattern("example.com", "other.com"))
    }

    @Test
    fun `a wildcard matches a real subdomain at any depth`() {
        assertTrue(hostMatchesPattern("*.example.com", "api.example.com"))
        assertTrue(hostMatchesPattern("*.example.com", "a.b.example.com"))
    }

    @Test
    fun `a wildcard does not match the bare domain itself`() {
        assertFalse(hostMatchesPattern("*.example.com", "example.com"))
    }

    @Test
    fun `a wildcard is not fooled by a shared suffix without a dot`() {
        assertFalse(hostMatchesPattern("*.example.com", "evilexample.com"))
    }

    @Test
    fun `matching ignores case`() {
        assertTrue(hostMatchesPattern("Example.COM", "example.com"))
        assertTrue(hostMatchesPattern("*.Example.com", "API.example.COM"))
    }

    @Test
    fun `a source with no declared hosts is unrestricted`() {
        assertTrue(isHostAllowed(hosts = emptyList(), allowAllHosts = false, host = "any.example"))
    }

    @Test
    fun `a declared allowlist blocks anything not on it`() {
        assertFalse(isHostAllowed(hosts = listOf("boundless.moe"), allowAllHosts = false, host = "evil.example"))
    }

    @Test
    fun `a declared allowlist admits a matching host`() {
        val hosts = listOf("boundless.moe", "*.boundless.moe")

        assertTrue(isHostAllowed(hosts = hosts, allowAllHosts = false, host = "cdn.boundless.moe"))
    }

    @Test
    fun `allow all hosts overrides a declared allowlist entirely`() {
        assertTrue(isHostAllowed(hosts = listOf("boundless.moe"), allowAllHosts = true, host = "evil.example"))
    }
}
