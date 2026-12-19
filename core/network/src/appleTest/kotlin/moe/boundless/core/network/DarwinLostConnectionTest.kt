package moe.boundless.core.network

import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSError
import platform.Foundation.NSPOSIXErrorDomain
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLErrorNotConnectedToInternet
import platform.Foundation.NSURLErrorTimedOut
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarwinLostConnectionTest {
    private fun failure(
        code: Long,
        domain: String? = NSURLErrorDomain,
    ) = DarwinHttpRequestException(NSError.errorWithDomain(domain, code, null))

    @Test
    fun `the session's lost connection is recognised`() {
        assertTrue(connectionWasLost(failure(NSURLErrorNetworkConnectionLost)))
    }

    @Test
    fun `it is found under a failure that wraps it`() {
        assertTrue(connectionWasLost(IllegalStateException("wrapped", failure(NSURLErrorNetworkConnectionLost))))
    }

    @Test
    fun `being offline or timing out is not a lost connection`() {
        assertFalse(connectionWasLost(failure(NSURLErrorNotConnectedToInternet)))
        assertFalse(connectionWasLost(failure(NSURLErrorTimedOut)))
    }

    @Test
    fun `the same number from another domain is not one`() {
        assertFalse(connectionWasLost(failure(NSURLErrorNetworkConnectionLost, NSPOSIXErrorDomain)))
    }

    @Test
    fun `a failure that is not the session's is not one`() {
        assertFalse(connectionWasLost(IllegalStateException("connection reset")))
    }
}
