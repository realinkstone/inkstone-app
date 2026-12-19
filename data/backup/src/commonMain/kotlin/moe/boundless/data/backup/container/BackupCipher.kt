package moe.boundless.data.backup.container

import moe.boundless.core.common.Outcome
import okio.Path

/**
 * Seals and opens the encrypted backup container: `E1 | salt 16 | nonce 12 | ciphertext | tag 16`. The key is PBKDF2 with
 * HMAC SHA 256 over the UTF-8 bytes of the password, the salt, 100,000 rounds and 32 bytes; the cipher is AES 256 GCM with a
 * 128 bit tag appended and no associated data. Both calls are file to file, so no platform copies a byte array through a
 * bridge, and both block: the caller runs them on its IO dispatcher. A failure is a value, never a throw.
 */
public interface BackupCipher {
    /** Encrypts the file [plain] (the gzip bytes of a payload) into [target], which holds the whole container afterwards. */
    public fun seal(
        plain: Path,
        target: Path,
        password: String,
    ): Outcome<Unit>

    /** Decrypts the container [file] into [target]. A wrong password and a damaged file fail alike, and leave no [target]. */
    public fun open(
        file: Path,
        target: Path,
        password: String,
    ): Outcome<Unit>

    /**
     * [text] in Unicode normalization form C, for the one retry of a password the reader typed on another keyboard. The
     * default returns it unchanged, which turns the retry off on a platform without the function.
     */
    public fun nfc(text: String): String = text
}
