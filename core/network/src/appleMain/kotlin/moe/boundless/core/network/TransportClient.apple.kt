package moe.boundless.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSHTTPCookieAcceptPolicy
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLRequestReloadIgnoringLocalCacheData
import platform.Foundation.NSURLSessionConfiguration

/**
 * Makes [configuration] stateless on the wire. The default configuration shares `NSHTTPCookieStorage` and `NSURLCache`
 * with the whole process, which would store `Set-Cookie` across sources, add cookies on top of the explicit header and
 * serve a cached GET past the source client's own 90 second window. One function, so a test can assert each value.
 */
internal fun applyStatelessSession(configuration: NSURLSessionConfiguration) {
    configuration.HTTPCookieStorage = null
    configuration.HTTPShouldSetCookies = false
    configuration.HTTPCookieAcceptPolicy = NSHTTPCookieAcceptPolicy.NSHTTPCookieAcceptPolicyNever
    configuration.URLCache = null
    configuration.requestCachePolicy = NSURLRequestReloadIgnoringLocalCacheData
}

/** NSURLSession through Ktor's Darwin engine, which decodes gzip itself and never follows a redirect on its own. */
internal actual fun createPlatformTransportClient(): HttpClient =
    HttpClient(Darwin) {
        configureTransportClient()
        engine { configureSession { applyStatelessSession(this) } }
    }

/** `NSURLErrorNetworkConnectionLost`, wherever it sits in the chain of causes. */
internal actual fun connectionWasLost(failure: Throwable): Boolean {
    var cause: Throwable? = failure
    while (cause != null) {
        val error = (cause as? DarwinHttpRequestException)?.origin
        if (error != null) return error.domain == NSURLErrorDomain && error.code == NSURLErrorNetworkConnectionLost
        cause = cause.cause
    }
    return false
}
