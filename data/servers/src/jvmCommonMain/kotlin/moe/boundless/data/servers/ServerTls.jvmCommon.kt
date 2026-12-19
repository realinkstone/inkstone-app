package moe.boundless.data.servers

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okio.ByteString.Companion.toByteString
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** OkHttp for Android and the JVM, with no cookies and no cache, and the certificate rule of [mode]. */
internal actual fun createServerClient(mode: TlsMode): HttpClient =
    HttpClient(OkHttp) {
        configureServerClient()
        engine {
            config {
                cookieJar(CookieJar.NO_COOKIES)
                cache(null)
                applyTls(mode)
            }
        }
    }

internal actual fun isCertificateFailure(failure: Throwable): Boolean {
    // OkHttp reports the first address it tried and keeps the others as suppressed, so a host whose first address refuses the
    // connection (an IPv6 one) hides the certificate failure of the address that answered.
    val queue = ArrayDeque<Throwable>()
    queue.add(failure)
    var seen = 0
    while (queue.isNotEmpty() && seen < MAX_CAUSES) {
        val cause = queue.removeFirst()
        seen += 1
        if (cause is CertificateException) return true
        if (cause is SSLException && cause.message?.contains("certificate", ignoreCase = true) == true) return true
        if (cause is SSLException && cause.javaClass.simpleName in handshakeFailures) return true
        cause.cause?.let { queue.add(it) }
        queue.addAll(cause.suppressed)
    }
    return false
}

private val handshakeFailures = setOf("SSLHandshakeException", "SSLPeerUnverifiedException")
private const val MAX_CAUSES = 8

internal fun sha256Of(certificate: X509Certificate): String =
    certificate.encoded
        .toByteString()
        .sha256()
        .hex()

private fun OkHttpClient.Builder.applyTls(mode: TlsMode) {
    if (mode is TlsMode.System) return
    val system = systemTrustManager()
    val manager = ServerTrustManager(system, mode)
    val context = SSLContext.getInstance("TLS")
    context.init(null, arrayOf(manager), null)
    sslSocketFactory(context.socketFactory, manager)
    val strict: HostnameVerifier = OkHttpClient().hostnameVerifier
    hostnameVerifier { host, session ->
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate
        when (mode) {
            is TlsMode.Capture -> true
            is TlsMode.Pinned -> (leaf != null && sha256Of(leaf) == mode.sha256) || strict.verify(host, session)
            TlsMode.System -> strict.verify(host, session)
        }
    }
}

private fun systemTrustManager(): X509TrustManager {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
}

/**
 * The platform's own validation, plus the one leaf the reader pinned. A pinned leaf is accepted whatever its issuer, name or dates,
 * because the reader chose that exact certificate; any other certificate still goes through normal validation. A capture client
 * accepts anything and reports the leaf, and is used only to read the certificate, never to send a login.
 */
internal class ServerTrustManager(
    private val system: X509TrustManager,
    private val mode: TlsMode,
) : X509TrustManager {
    override fun checkClientTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
    ) = system.checkClientTrusted(chain, authType)

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>,
        authType: String,
    ) {
        val leaf = chain.firstOrNull() ?: throw CertificateException("The server sent no certificate.")
        when (mode) {
            is TlsMode.Capture -> mode.onCertificate(PresentedCertificate(sha256Of(leaf), leaf.subjectX500Principal.name))
            is TlsMode.Pinned -> if (sha256Of(leaf) != mode.sha256) system.checkServerTrusted(chain, authType)
            TlsMode.System -> system.checkServerTrusted(chain, authType)
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
}
