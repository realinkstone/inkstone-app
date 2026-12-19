package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalAddressTest {
    @Test
    fun `loopback private and link local addresses are local`() {
        listOf(
            "http://localhost/x",
            "http://127.0.0.1:8080/a",
            "http://192.168.1.1/admin",
            "http://10.0.0.5",
            "http://172.20.0.1/",
            "http://169.254.169.254/latest",
            "http://[::1]/x",
            "http://[fe80::1]/x",
            "http://printer.local/",
            "http://user:pw@192.168.0.2:81/p",
        ).forEach { assertTrue(isLocalAddress(it), it) }
    }

    @Test
    fun `public hosts are not local`() {
        listOf(
            "https://example.com/a",
            "https://172.32.0.1/",
            "https://8.8.8.8/",
            "https://192.169.0.1/",
            "https://evil.com/?next=http://127.0.0.1",
        ).forEach { assertFalse(isLocalAddress(it), it) }
    }
}
