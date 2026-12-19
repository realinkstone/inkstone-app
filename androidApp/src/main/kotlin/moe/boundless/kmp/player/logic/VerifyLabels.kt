package moe.boundless.kmp.player.logic

import moe.boundless.core.common.AppError
import moe.boundless.core.common.ErrorKind
import moe.boundless.core.common.ScreenError

/** The words of the Verify button, so a test pins the sentence without resources. */
internal interface VerifyWords {
    fun verifyOne(host: String): String

    fun verifyTwo(
        first: String,
        second: String,
    ): String

    fun verifyMany(count: Int): String
}

/** What the Verify button of a failure card says. The origins come from `VideoFailure.challengeOrigins`, already checked. */
internal object VerifyLabels {
    /** The hosts of [origins] in order, once each. An origin that names no host is dropped. */
    fun hosts(origins: List<String>): List<String> = origins.mapNotNull(::hostOf).distinct()

    /** "Verify vixsrc.to", "Verify a.to and b.to" or "Verify 3 sites". Null when no origin names a host. */
    fun text(
        origins: List<String>,
        words: VerifyWords,
    ): String? {
        val hosts = hosts(origins)
        return when (hosts.size) {
            0 -> null
            1 -> words.verifyOne(hosts[0])
            2 -> words.verifyTwo(hosts[0], hosts[1])
            else -> words.verifyMany(hosts.size)
        }
    }

    /** The lower case host of an `https://host` origin, or null. */
    fun hostOf(origin: String): String? {
        val authority =
            origin
                .substringAfter("://", origin)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
                .substringAfterLast('@')
        val host = if (authority.startsWith("[")) authority.substringBefore(']') + "]" else authority.substringBefore(':')
        return host.trim().lowercase().takeIf { it.isNotEmpty() }
    }
}
