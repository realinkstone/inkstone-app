package moe.boundless.core.security.sealed

import javax.crypto.SecretKey

/** Where [AesGcmSealer] gets its AES key: the Android Keystore on a device, a software key in the JVM tests. */
internal interface KeySource {
    /** The key if there is one, never creating it. Null when it was never made or the keystore was reset. */
    fun existing(): SecretKey?

    /** The key, made first when it is missing. */
    fun obtain(): SecretKey
}
