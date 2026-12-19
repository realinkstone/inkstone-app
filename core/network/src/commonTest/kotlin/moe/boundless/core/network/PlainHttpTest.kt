package moe.boundless.core.network

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlainHttpTest {
    @Test
    fun `home network addresses may use plain http`() {
        listOf(
            "192.168.1.20",
            "10.0.0.5",
            "172.16.4.2",
            "172.31.255.1",
            "127.0.0.1",
            "169.254.3.3",
            "100.101.102.103",
            "localhost",
            "nas",
            "nas.local",
            "komga.lan",
            "box.home.arpa",
            "media.internal",
            "[::1]",
            "fd12::4",
            "fe80::1%en0",
        ).forEach { assertTrue(PlainHttp.allowed(it), it) }
    }

    @Test
    fun `public names and addresses need https`() {
        listOf(
            "example.com",
            "komga.example.org",
            "8.8.8.8",
            "172.32.0.1",
            "192.169.1.1",
            "100.128.0.1",
            "2001:db8::1",
            "",
            "1.2.3",
            "localhost.example.com",
        ).forEach { assertFalse(PlainHttp.allowed(it), it) }
    }
}
