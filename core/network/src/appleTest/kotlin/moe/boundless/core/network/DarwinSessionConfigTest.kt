package moe.boundless.core.network

import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class DarwinSessionConfigTest {
    private fun configured(): NSURLSessionConfiguration =
        NSURLSessionConfiguration.defaultSessionConfiguration.also {
            applyStatelessSession(it)
        }

    @Test
    fun `the session has no cookie storage`() {
        assertNull(configured().HTTPCookieStorage)
    }

    @Test
    fun `the session sets no cookies by itself`() {
        assertFalse(configured().HTTPShouldSetCookies)
    }

    @Test
    fun `the session accepts no cookies`() {
        assertEquals(NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever, configured().HTTPCookieAcceptPolicy)
    }

    @Test
    fun `the session has no url cache`() {
        assertNull(configured().URLCache)
    }

    @Test
    fun `the session ignores the local cache`() {
        assertEquals(NSURLRequestReloadIgnoringLocalCacheData, configured().requestCachePolicy)
    }

    @Test
    fun `a client for the transport builds on the Darwin engine`() {
        createTransportClient().close()
    }
}
