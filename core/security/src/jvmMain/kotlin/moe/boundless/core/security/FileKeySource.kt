package moe.boundless.core.security

import moe.boundless.core.security.sealed.KeySource
import java.io.IOException
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/**
 * The AES key of the secret store, kept in a file wrapped by a [KeyProtector]. The desktop has no keystore the way Android has, so
 * the key is made once, wrapped with what the OS offers and written beside the secrets. A key that cannot be unwrapped (a copied
 * profile, a reset account) reads as missing, and the next [obtain] makes a new one, as the Android source does for a dead key.
 */
internal class FileKeySource(
    private val file: Path,
    private val protector: KeyProtector,
) : KeySource {
    override fun existing(): SecretKey? = read()

    // One thread makes the key, or two could each make one and leave values sealed with the lost one.
    @Synchronized
    override fun obtain(): SecretKey = read() ?: create()

    private fun read(): SecretKey? {
        if (!Files.isRegularFile(file)) return null
        val wrapped =
            try {
                Files.readAllBytes(file)
            } catch (e: IOException) {
                return null
            }
        val plain = protector.unprotect(wrapped) ?: return null
        if (plain.size != KEY_BYTES) return null
        // A key written in an older, weaker form is written again in the current one.
        if (protector.needsRewrap(wrapped)) runCatching { write(protector.protect(plain)) }
        return SecretKeySpec(plain, ALGORITHM)
    }

    private fun create(): SecretKey {
        val plain = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        write(protector.protect(plain))
        return SecretKeySpec(plain, ALGORITHM)
    }

    private fun write(bytes: ByteArray) {
        Files.createDirectories(file.parent)
        val temporary = file.resolveSibling("${file.fileName}.tmp")
        // Made for the owner alone from the first byte, not narrowed after the key is already on disk.
        Files.deleteIfExists(temporary)
        if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
            Files.createFile(temporary, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        }
        Files.write(temporary, bytes)
        keepToOwner(temporary)
        // A crash leaves the old key whole: the new bytes are complete before they take its place.
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun keepToOwner(path: Path) {
        if ("posix" in FileSystems.getDefault().supportedFileAttributeViews()) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
        }
    }

    private companion object {
        const val KEY_BYTES = 32
        const val ALGORITHM = "AES"
    }
}
