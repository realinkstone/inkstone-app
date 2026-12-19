package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.FileSystem
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class JcaBackupCipherTest {
    private val cipher = JcaBackupCipher()
    private val plain = "boundless backup".encodeToByteArray()

    private fun hex(text: String): ByteArray = ByteArray(text.length / 2) { text.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    private fun sealOf(
        files: TempFiles,
        bytes: ByteArray,
        password: String = GoldenBackup.PASSWORD,
    ): ByteArray {
        val source = files.write("plain", bytes)
        val target = files.file("sealed")
        assertIs<Outcome.Success<Unit>>(cipher.seal(source, target, password))
        return files.read(target)
    }

    private fun failureOf(
        files: TempFiles,
        sealed: ByteArray,
        password: String = GoldenBackup.PASSWORD,
    ): AppError {
        val source = files.write("input", sealed)
        val target = files.file("opened")
        val failure = assertIs<Outcome.Failure>(cipher.open(source, target, password))
        assertFalse(files.exists(target), "no plaintext is left behind")
        return failure.error
    }

    @Test
    fun `pbkdf2 matches the first rfc 7914 vector`() {
        val key = JcaPrimitives.pbkdf2("passwd", "salt".encodeToByteArray(), 1, 64)

        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc" +
                "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            key.toHex(),
        )
    }

    @Test
    fun `pbkdf2 matches the second rfc 7914 vector`() {
        val key = JcaPrimitives.pbkdf2("Password", "NaCl".encodeToByteArray(), 80000, 64)

        assertEquals(
            "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56" +
                "a1d425a1225833549adb841b51c9b3176a272bdebba1d078478f62b397f33c8d",
            key.toHex(),
        )
    }

    @Test
    fun `pbkdf2 gives the published 32 byte key for 4096 rounds`() {
        val key = JcaPrimitives.pbkdf2("password", "salt".encodeToByteArray(), 4096, 32)

        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", key.toHex())
    }

    @Test
    fun `the container key is 32 bytes at 100000 rounds as computed outside the jvm`() {
        // From python hashlib.pbkdf2_hmac, so the iteration count and the UTF-8 password encoding are not our own claim.
        val salt = ByteArray(16) { it.toByte() }

        assertEquals(
            "49d49c25f597846209f0d92e7770ab64e1c75e94b4ce6c509265ee67175d2a1e",
            JcaPrimitives.containerKey(GoldenBackup.PASSWORD, salt).toHex(),
        )
        assertEquals(
            "4d90bfd2a4689837ba9ed849bc4c90ecf021881902b0ab507db7648552ee25e5",
            JcaPrimitives.containerKey("pässwörd 中文", salt).toHex(),
        )
    }

    @Test
    fun `aes 256 gcm matches nist test case 13 with an empty plaintext`() {
        val sealed = JcaPrimitives.gcmSeal(ByteArray(32), ByteArray(12), ByteArray(0))

        assertEquals("530f8afbc74536b9a963b4f1c4cb738b", sealed.toHex())
    }

    @Test
    fun `aes 256 gcm matches nist test case 14`() {
        val sealed = JcaPrimitives.gcmSeal(ByteArray(32), ByteArray(12), ByteArray(16))

        assertEquals("cea7403d4d606b6e074ec5d3baf39d18" + "d0d1c8a799996bf0265b98b5d48ab919", sealed.toHex())
    }

    @Test
    fun `aes 256 gcm matches nist test case 15 and opens it again`() {
        val key = hex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308")
        val nonce = hex("cafebabefacedbaddecaf888")
        val message =
            hex(
                "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
                    "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b391aafd255",
            )

        val sealed = JcaPrimitives.gcmSeal(key, nonce, message)

        assertEquals(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662898015ad" +
                "b094dac5d93471bdec1a502270e3cc6c",
            sealed.toHex(),
        )
        assertContentEquals(message, JcaPrimitives.gcmOpen(key, nonce, sealed, 0, sealed.size))
    }

    @Test
    fun `a sealed file is the marker salt nonce ciphertext and tag`() =
        TempFiles.use { files ->
            val sealed = sealOf(files, plain)

            assertEquals(1 + 16 + 12 + plain.size + 16, sealed.size)
            assertEquals(0xE1, sealed[0].toInt() and 0xFF)

            // Read it back by hand with nothing from the cipher: the tag is appended and there is no associated data.
            val salt = sealed.copyOfRange(1, 17)
            val nonce = sealed.copyOfRange(17, 29)
            val key = JcaPrimitives.pbkdf2(GoldenBackup.PASSWORD, salt, 100_000, 32)
            val byHand = Cipher.getInstance("AES/GCM/NoPadding")
            byHand.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            assertContentEquals(plain, byHand.doFinal(sealed, 29, sealed.size - 29))
        }

    @Test
    fun `a container built by hand from fixed parts opens`() =
        TempFiles.use { files ->
            // Salt 00 to 0f, nonce a0 to ab, the golden password. Locks the layout against later changes.
            val container =
                hex(
                    "e1000102030405060708090a0b0c0d0e0fa0a1a2a3a4a5a6a7a8a9aaab" +
                        "4b3c0e3b212a9a44e4aea577c0b516e7b9277dbce40c0d7dc3f233925b3187c6",
                )
            val target = files.file("opened")

            assertIs<Outcome.Success<Unit>>(cipher.open(files.write("known", container), target, GoldenBackup.PASSWORD))

            assertContentEquals(plain, files.read(target))
        }

    @Test
    fun `a payload round trips`() =
        TempFiles.use { files ->
            val sealed = files.write("sealed", sealOf(files, plain))
            val target = files.file("opened")

            assertIs<Outcome.Success<Unit>>(cipher.open(sealed, target, GoldenBackup.PASSWORD))

            assertContentEquals(plain, files.read(target))
        }

    @Test
    fun `an empty payload and a large one round trip`() =
        TempFiles.use { files ->
            for (size in listOf(0, 1, 1 shl 20)) {
                val bytes = ByteArray(size) { (it * 31).toByte() }
                val sealed = files.write("sealed-$size", sealOf(files, bytes))
                val target = files.file("opened-$size")

                assertIs<Outcome.Success<Unit>>(cipher.open(sealed, target, GoldenBackup.PASSWORD))

                assertContentEquals(bytes, files.read(target))
            }
        }

    @Test
    fun `a password with accents and cjk round trips`() =
        TempFiles.use { files ->
            val password = "pässwörd 中文 🔒"
            val sealed = files.write("sealed", sealOf(files, plain, password))
            val target = files.file("opened")

            assertIs<Outcome.Success<Unit>>(cipher.open(sealed, target, password))

            assertContentEquals(plain, files.read(target))
        }

    @Test
    fun `two seals of the same bytes differ`() =
        TempFiles.use { files ->
            val first = sealOf(files, plain)
            val second = sealOf(files, plain)

            assertNotEquals(first.toHex(), second.toHex())
            assertNotEquals(first.copyOfRange(1, 17).toHex(), second.copyOfRange(1, 17).toHex())
            assertNotEquals(first.copyOfRange(17, 29).toHex(), second.copyOfRange(17, 29).toHex())
        }

    @Test
    fun `a wrong password is the one message`() =
        TempFiles.use { files ->
            val error = failureOf(files, sealOf(files, plain), password = "wrong horse")

            assertIs<AppError.InvalidInput>(error)
            assertEquals("Wrong password, or this backup file is corrupted.", error.message)
        }

    @Test
    fun `a truncated file fails`() =
        TempFiles.use { files ->
            val sealed = sealOf(files, plain)

            assertIs<AppError.InvalidInput>(failureOf(files, sealed.copyOf(sealed.size - 5)))
        }

    @Test
    fun `a file shorter than the header fails`() =
        TempFiles.use { files ->
            val sealed = sealOf(files, plain)

            for (length in listOf(0, 1, 28, 44)) {
                assertIs<AppError.InvalidInput>(failureOf(files, sealed.copyOf(length)), "length $length")
            }
        }

    @Test
    fun `a flipped byte anywhere fails`() =
        TempFiles.use { files ->
            val sealed = sealOf(files, plain)

            for (index in listOf(1, 16, 17, 28, 29, 35, sealed.size - 17, sealed.size - 16, sealed.size - 1)) {
                val damaged = sealed.copyOf()
                damaged[index] = (damaged[index].toInt() xor 0x01).toByte()
                assertIs<AppError.InvalidInput>(failureOf(files, damaged), "byte $index")
            }
        }

    @Test
    fun `a file without the marker fails`() =
        TempFiles.use { files ->
            val sealed = sealOf(files, plain)
            sealed[0] = 0x1F

            assertIs<AppError.InvalidInput>(failureOf(files, sealed))
        }

    @Test
    fun `an extra byte at the end fails`() =
        TempFiles.use { files ->
            assertIs<AppError.InvalidInput>(failureOf(files, sealOf(files, plain) + byteArrayOf(0)))
        }

    @Test
    fun `opening a missing file fails as storage`() =
        TempFiles.use { files ->
            val failure = assertIs<Outcome.Failure>(cipher.open(files.file("nothing"), files.file("opened"), GoldenBackup.PASSWORD))

            assertIs<AppError.Storage>(failure.error)
        }

    @Test
    fun `sealing a missing file fails and leaves no target`() =
        TempFiles.use { files ->
            val target = files.file("sealed")

            assertIs<Outcome.Failure>(cipher.seal(files.file("nothing"), target, GoldenBackup.PASSWORD))

            assertFalse(files.exists(target))
        }

    @Test
    fun `an empty password is refused on seal`() =
        TempFiles.use { files ->
            val failure = assertIs<Outcome.Failure>(cipher.seal(files.write("plain", plain), files.file("sealed"), ""))

            assertIs<AppError.InvalidInput>(failure.error)
        }

    @Test
    fun `a file past the cap is refused before it is read`() =
        TempFiles.use { files ->
            val small = JcaBackupCipher(FileSystem.SYSTEM, SecureRandom(), maxBytes = 100)
            val target = files.file("out")

            val sealing = assertIs<Outcome.Failure>(small.seal(files.write("plain", ByteArray(56)), target, "any"))
            val opening = assertIs<Outcome.Failure>(small.open(files.write("big", ByteArray(101) { 0xE1.toByte() }), target, "any"))

            assertIs<AppError.InvalidInput>(sealing.error)
            assertIs<AppError.InvalidInput>(opening.error)
            assertFalse(files.exists(target))
            assertIs<Outcome.Success<Unit>>(small.seal(files.write("fits", ByteArray(55)), target, "any"))
            assertEquals(100, files.read(target).size)
        }

    @Test
    fun `nfc composes a decomposed letter and leaves a composed one`() {
        assertEquals("é", cipher.nfc("é"))
        assertEquals("é", cipher.nfc("é"))
        assertEquals("plain", cipher.nfc("plain"))
    }

    @Test
    fun `the primitives raise a tag failure for a wrong key`() {
        val sealed = JcaPrimitives.gcmSeal(ByteArray(32), ByteArray(12), plain)

        assertFailsWith<GeneralSecurityException> { JcaPrimitives.gcmOpen(ByteArray(32) { 1 }, ByteArray(12), sealed, 0, sealed.size) }
        assertTrue(sealed.size == plain.size + 16)
    }
}
