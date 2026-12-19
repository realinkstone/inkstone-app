package moe.boundless.data.backup.container

import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContainerSnifferTest {
    private fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

    private fun sniff(vararg values: Int): ContainerKind = ContainerSniffer.sniff(bytes(*values))

    @Test
    fun `a leading e1 is the encrypted container`() {
        assertEquals(ContainerKind.Encrypted, sniff(0xE1))
        assertEquals(ContainerKind.Encrypted, sniff(0xE1, 0x7B, 0x00))
    }

    @Test
    fun `zip is the whole local file header`() {
        assertTrue(ContainerSniffer.looksLikeZip(bytes(0x50, 0x4B, 0x03, 0x04, 0x14)))
        assertFalse(ContainerSniffer.looksLikeZip(bytes(0x50, 0x4B)))
        assertFalse(ContainerSniffer.looksLikeZip(bytes(0x50, 0x4B, 0x05, 0x06)))
        assertFalse(ContainerSniffer.looksLikeZip(bytes(0x1F, 0x8B, 0x08)))
        assertFalse(ContainerSniffer.looksLikeZip(ByteArray(0)))
        assertEquals(ContainerKind.Zip, sniff(0x50, 0x4B, 0x03, 0x04))
    }

    @Test
    fun `gzip is both magic bytes`() {
        assertEquals(ContainerKind.Gzip, sniff(0x1F, 0x8B, 0x08))
        assertEquals(ContainerKind.Protobuf, sniff(0x1F))
        assertEquals(ContainerKind.Protobuf, sniff(0x1F, 0x8A))
    }

    @Test
    fun `json is a brace or a bracket past a byte order mark and blanks`() {
        assertTrue(ContainerSniffer.looksLikeJson("{\"version\":1}".encodeToByteArray()))
        assertTrue(ContainerSniffer.looksLikeJson("[1]".encodeToByteArray()))
        assertTrue(ContainerSniffer.looksLikeJson(bytes(0xEF, 0xBB, 0xBF, 0x7B)))
        assertTrue(ContainerSniffer.looksLikeJson(bytes(0x20, 0x09, 0x0D, 0x7B)))
        assertTrue(ContainerSniffer.looksLikeJson(bytes(0xEF, 0xBB, 0xBF, 0x20, 0x09, 0x0D, 0x5B)))
        assertEquals(ContainerKind.Json, sniff(0x7B))
        assertEquals(ContainerKind.Json, sniff(0x5B))
    }

    @Test
    fun `a newline before the brace is not skipped`() {
        assertFalse(ContainerSniffer.looksLikeJson(bytes(0x0A, 0x7B, 0x08, 0x01)))
        assertEquals(ContainerKind.Protobuf, sniff(0x0A, 0x7B))
    }

    @Test
    fun `a mihon backup is not mistaken for json`() {
        assertFalse(ContainerSniffer.looksLikeJson(bytes(0x0A, 0xE4, 0x4A, 0x08)))
        assertEquals(ContainerKind.Protobuf, sniff(0x0A, 0xE4, 0x4A, 0x08))
    }

    @Test
    fun `a partial byte order mark is not json`() {
        assertFalse(ContainerSniffer.looksLikeJson(bytes(0xEF, 0xBB, 0x7B)))
        assertFalse(ContainerSniffer.looksLikeJson(bytes(0xEF, 0xBB, 0xBF)))
    }

    @Test
    fun `an empty head is protobuf as in flutter`() {
        assertFalse(ContainerSniffer.looksLikeJson(ByteArray(0)))
        assertFalse(ContainerSniffer.looksLikeEncrypted(ByteArray(0)))
        assertEquals(ContainerKind.Protobuf, ContainerSniffer.sniff(ByteArray(0)))
    }

    @Test
    fun `the checks run encrypted then zip then gzip then json`() {
        assertEquals(ContainerKind.Zip, sniff(0x50, 0x4B, 0x03, 0x04, 0x7B))
        assertEquals(ContainerKind.Gzip, sniff(0x1F, 0x8B, 0x7B))
        assertEquals(ContainerKind.Json, sniff(0x20, 0x7B, 0x1F, 0x8B))
    }

    @Test
    fun `every first byte value is read by the same rules`() {
        for (first in 0..255) {
            val expected =
                when (first) {
                    0xE1 -> ContainerKind.Encrypted
                    0x7B, 0x5B -> ContainerKind.Json
                    else -> ContainerKind.Protobuf
                }
            assertEquals(expected, sniff(first, 0x00, 0x00, 0x00, 0x00), "first byte $first")
            assertEquals(expected, sniff(first), "lone first byte $first")
        }
    }

    @Test
    fun `every first byte value followed by a brace`() {
        for (first in 0..255) {
            val expected =
                when (first) {
                    0xE1 -> ContainerKind.Encrypted
                    0x20, 0x09, 0x0D, 0x7B, 0x5B -> ContainerKind.Json
                    else -> ContainerKind.Protobuf
                }
            assertEquals(expected, sniff(first, 0x7B), "first byte $first")
        }
    }

    @Test
    fun `every first byte value followed by the second gzip byte`() {
        for (first in 0..255) {
            val expected =
                when (first) {
                    0xE1 -> ContainerKind.Encrypted
                    0x1F -> ContainerKind.Gzip
                    0x7B, 0x5B -> ContainerKind.Json
                    else -> ContainerKind.Protobuf
                }
            assertEquals(expected, sniff(first, 0x8B, 0x08), "first byte $first")
        }
    }

    @Test
    fun `sniffing a source leaves it unread`() {
        val source = Buffer().writeUtf8("  {\"version\":1}")

        assertEquals(ContainerKind.Json, ContainerSniffer.sniff(source))
        assertEquals("  {\"version\":1}", source.readUtf8())
    }

    @Test
    fun `sniffing a source sees past a long run of blanks`() {
        val source = Buffer().writeUtf8(" ".repeat(10_000) + "[]")

        assertEquals(ContainerKind.Json, ContainerSniffer.sniff(source))
    }

    @Test
    fun `sniffing an empty source is protobuf`() {
        assertEquals(ContainerKind.Protobuf, ContainerSniffer.sniff(Buffer()))
    }
}
