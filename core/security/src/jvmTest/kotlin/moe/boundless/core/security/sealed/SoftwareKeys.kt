package moe.boundless.core.security.sealed

import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** An AES-256 key held in memory, standing in for the Keystore so the real sealing code runs on the JVM. */
internal class SoftwareKeys(
    private var key: SecretKey? = newKey(),
) : KeySource {
    override fun existing(): SecretKey? = key

    override fun obtain(): SecretKey = key ?: newKey().also { key = it }

    /** Forgets the key, as a reset keystore or a restored backup on another device does. */
    fun lose() {
        key = null
    }

    companion object {
        fun newKey(): SecretKey =
            KeyGenerator
                .getInstance("AES")
                .apply { init(256) }
                .generateKey()
    }
}
