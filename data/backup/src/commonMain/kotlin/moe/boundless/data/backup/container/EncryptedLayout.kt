package moe.boundless.data.backup.container

/** The byte layout and key settings of the encrypted container: `E1 | salt 16 | nonce 12 | ciphertext | tag 16`. */
internal object EncryptedLayout {
    /** The first byte of an encrypted file. No gzip, zip or JSON file starts with it. */
    const val MARKER: Int = 0xE1
    const val SALT_BYTES: Int = 16
    const val NONCE_BYTES: Int = 12
    const val TAG_BYTES: Int = 16

    /** The marker, the salt and the nonce, which sit in the clear before the ciphertext. */
    const val HEADER_BYTES: Int = 1 + SALT_BYTES + NONCE_BYTES

    /** The smallest possible file: the header and a tag around an empty ciphertext. */
    const val MIN_BYTES: Int = HEADER_BYTES + TAG_BYTES

    /** What the container adds to the plaintext. */
    const val OVERHEAD_BYTES: Int = MIN_BYTES

    /** Fixed by the Flutter app, and the container has no field to say otherwise. */
    const val PBKDF2_ITERATIONS: Int = 100_000
    const val KEY_BYTES: Int = 32
}
