package moe.boundless.core.security

import moe.boundless.core.common.Outcome
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString

/**
 * The PIN of one lock (App Lock, Parental Controls) kept in the [SecretStore] as a salted SHA-256, the salt and the hash under two
 * keys of the lock's [namespace]. The PIN itself is never stored and never leaves this class. A PIN is a credential, so it goes
 * where a password does and not into the preferences.
 *
 * The keys are the Flutter app's (`app_lock_pin_hash_v1` and so on), so a record means the same thing in both. A key that cannot be
 * read reads as no record: the caller then offers a reset and never another guess.
 */
public class PinVault(
    private val secrets: SecretStore,
    private val random: SecureRandomBytes,
    namespace: String,
) {
    private val hashKey = "${namespace}_pin_hash_v1"
    private val saltKey = "${namespace}_pin_salt_v1"

    /** Whether there is a PIN to check a guess against. */
    public suspend fun hasRecord(): Boolean = read(hashKey) != null && read(saltKey) != null

    /** Replaces the PIN with [pin], under a fresh salt. */
    public suspend fun set(pin: String): Outcome<Unit> {
        val salt = newSalt()
        return when (val wrote = secrets.put(saltKey, salt)) {
            is Outcome.Failure -> wrote
            is Outcome.Success -> secrets.put(hashKey, hash(pin, salt))
        }
    }

    /** Whether [pin] is the stored one. False when there is none. Compares every character, so the time does not tell how close it was. */
    public suspend fun matches(pin: String): Boolean {
        val hash = read(hashKey) ?: return false
        val salt = read(saltKey) ?: return false
        return constantTimeEquals(hash(pin, salt), hash)
    }

    /** Forgets the PIN. Succeeds when there was none. */
    public suspend fun clear(): Outcome<Unit> =
        when (val first = secrets.remove(hashKey)) {
            is Outcome.Failure -> first
            is Outcome.Success -> secrets.remove(saltKey)
        }

    private suspend fun read(key: String): String? = (secrets.get(key) as? Outcome.Success)?.value

    private fun newSalt(): String = random.bytes(SALT_BYTES).toByteString().base64Url()

    private fun hash(
        pin: String,
        salt: String,
    ): String = "$salt:$pin".encodeUtf8().sha256().hex()

    private fun constantTimeEquals(
        a: String,
        b: String,
    ): Boolean {
        var difference = a.length xor b.length
        for (i in 0 until minOf(a.length, b.length)) difference = difference or (a[i].code xor b[i].code)
        return difference == 0
    }

    private companion object {
        const val SALT_BYTES = 16
    }
}
