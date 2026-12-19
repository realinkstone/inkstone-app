package moe.boundless.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import moe.boundless.core.security.sealed.KeySource
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * The AES-256 key of the secrets file, held by the Android Keystore under [alias]. It is for GCM with no padding and
 * randomized encryption, and it is not tied to the device being unlocked, so background work can read secrets.
 */
internal class AndroidKeystoreKeys(
    private val alias: String = KEY_ALIAS,
) : KeySource {
    override fun existing(): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    // One thread makes the key, or two could each make one and leave values sealed with the lost one.
    @Synchronized
    override fun obtain(): SecretKey {
        val store = keyStore()
        val found =
            try {
                store.getKey(alias, null) as? SecretKey
            } catch (e: UnrecoverableKeyException) {
                // A key that can no longer be used is replaced, since nothing sealed with it can be read anyway.
                store.deleteEntry(alias)
                null
            }
        return found ?: generate()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun generate(): SecretKey {
        val spec =
            KeyGenParameterSpec
                .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .setRandomizedEncryptionRequired(true)
                .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(spec)
        return generator.generateKey()
    }

    private companion object {
        const val KEY_ALIAS = "moe.boundless.secrets.v1"
        private const val PROVIDER = "AndroidKeyStore"
        private const val KEY_BITS = 256
    }
}
