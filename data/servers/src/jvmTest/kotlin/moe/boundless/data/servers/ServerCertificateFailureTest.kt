package moe.boundless.data.servers

import java.io.IOException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ServerCertificateFailureTest {
    @Test
    fun `a certificate failure under the cause is found`() {
        val failure = IOException("closed", SSLHandshakeException("handshake").apply { initCause(CertificateException("untrusted")) })
        assertTrue(isCertificateFailure(failure))
    }

    @Test
    fun `a certificate failure kept as suppressed behind a refused first address is found`() {
        // OkHttp throws the error of the first address (an IPv6 one that refused) and keeps the later ones as suppressed.
        val refused = java.net.ConnectException("Failed to connect to localhost/[::1]:25601")
        refused.addSuppressed(SSLHandshakeException("PKIX path building failed").apply { initCause(CertificateException("untrusted")) })
        assertTrue(isCertificateFailure(refused))
    }

    @Test
    fun `a plain network failure is not a certificate failure`() {
        val refused = java.net.ConnectException("Connection refused")
        refused.addSuppressed(IOException("timeout"))
        assertFalse(isCertificateFailure(refused))
    }
}
