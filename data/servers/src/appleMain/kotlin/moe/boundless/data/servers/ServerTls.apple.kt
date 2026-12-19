@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package moe.boundless.data.servers

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import okio.ByteString.Companion.toByteString
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFRelease
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeUseCredential
import platform.Foundation.credentialForTrust
import platform.Foundation.serverTrust
import platform.Security.SecCertificateCopyData
import platform.Security.SecCertificateCopySubjectSummary
import platform.Security.SecCertificateRef
import platform.Security.SecTrustCopyCertificateChain

// -1200 secure connection failed, -1201 to -1204 and -1205 the server certificate is bad, expired, unknown root, not yet valid, or refused.
private val certificateCodes = setOf(-1200L, -1201L, -1202L, -1203L, -1204L, -1205L)

/** NSURLSession through Ktor's Darwin engine, stateless, with the certificate rule of [mode] answered in the challenge handler. */
internal actual fun createServerClient(mode: TlsMode): HttpClient =
    HttpClient(Darwin) {
        configureServerClient()
        engine {
            configureSession {
                HTTPCookieStorage = null
                HTTPShouldSetCookies = false
                HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
                URLCache = null
                requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
            }
            if (mode !is TlsMode.System) {
                handleChallenge { _, _, challenge, completionHandler ->
                    val trust = challenge.protectionSpace.serverTrust
                    if (challenge.protectionSpace.authenticationMethod != NSURLAuthenticationMethodServerTrust || trust == null) {
                        completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
                        return@handleChallenge
                    }
                    val leaf = leafOf(trust.reinterpret())
                    val accept =
                        when (mode) {
                            is TlsMode.Capture -> {
                                leaf?.let { mode.onCertificate(it) }
                                true
                            }

                            is TlsMode.Pinned -> {
                                leaf != null && leaf.sha256 == mode.sha256
                            }

                            TlsMode.System -> {
                                false
                            }
                        }
                    if (accept) {
                        completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(trust))
                    } else {
                        completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
                    }
                }
            }
        }
    }

private fun leafOf(trust: platform.Security.SecTrustRef): PresentedCertificate? {
    val chain = SecTrustCopyCertificateChain(trust) ?: return null
    try {
        if (CFArrayGetCount(chain) < 1) return null
        @Suppress("UNCHECKED_CAST")
        val certificate = CFArrayGetValueAtIndex(chain, 0) as SecCertificateRef? ?: return null
        val data = SecCertificateCopyData(certificate) ?: return null
        val bytes =
            try {
                CFDataGetBytePtr(data)?.readBytes(CFDataGetLength(data).toInt()) ?: return null
            } finally {
                CFRelease(data)
            }
        val subject = SecCertificateCopySubjectSummary(certificate)?.let { CFBridgingRelease(it) as? String }.orEmpty()
        return PresentedCertificate(bytes.toByteString().sha256().hex(), subject)
    } finally {
        CFRelease(chain)
    }
}

/** An NSURLError about the server's certificate, wherever it sits in the chain of causes. */
internal actual fun isCertificateFailure(failure: Throwable): Boolean {
    var cause: Throwable? = failure
    while (cause != null) {
        val error = (cause as? DarwinHttpRequestException)?.origin
        if (error != null) return error.domain == NSURLErrorDomain && error.code in certificateCodes
        cause = cause.cause
    }
    return false
}
