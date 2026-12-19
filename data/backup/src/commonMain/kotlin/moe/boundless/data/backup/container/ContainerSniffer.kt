package moe.boundless.data.backup.container

import okio.BufferedSource

/** What a backup file is, decided from its first bytes (backup 3.1). */
internal enum class ContainerKind {
    /** This app's encrypted container. */
    Encrypted,

    /** A Paperback archive. */
    Zip,

    /** Gzip, around a payload or a Mihon backup. */
    Gzip,

    /** Own payload, legacy JSON or a Boundless 2 backup. */
    Json,

    /** A Mihon backup with its gzip layer already off. */
    Protobuf,
}

/** Reads a file by content, never by extension, in the order of the Flutter app. */
internal object ContainerSniffer {
    /** How much of a stream is looked at. Only a very long run of blanks before a JSON value could need more. */
    const val HEAD_BYTES: Int = 64 * 1024

    private const val GZIP_ID1 = 0x1F
    private const val GZIP_ID2 = 0x8B
    private const val BRACE = 0x7B
    private const val BRACKET = 0x5B

    /**
     * Encrypted, zip, gzip, JSON, else protobuf. An empty head is protobuf too, as in Flutter, and the Mihon reader then
     * refuses it.
     */
    fun sniff(head: ByteArray): ContainerKind =
        when {
            looksLikeEncrypted(head) -> ContainerKind.Encrypted
            looksLikeZip(head) -> ContainerKind.Zip
            looksLikeGzip(head) -> ContainerKind.Gzip
            looksLikeJson(head) -> ContainerKind.Json
            else -> ContainerKind.Protobuf
        }

    /** Sniffs the start of [source] without consuming it. Throws what reading it throws, such as damaged gzip data. */
    fun sniff(source: BufferedSource): ContainerKind {
        val look = source.peek()
        look.request(HEAD_BYTES.toLong())
        return sniff(look.readByteArray(minOf(look.buffer.size, HEAD_BYTES.toLong())))
    }

    fun looksLikeEncrypted(head: ByteArray): Boolean = head.isNotEmpty() && head.at(0) == EncryptedLayout.MARKER

    /** The local file header of a zip, which is what a Paperback archive starts with. */
    fun looksLikeZip(head: ByteArray): Boolean =
        head.size >= 4 && head.at(0) == 'P'.code && head.at(1) == 'K'.code && head.at(2) == 3 && head.at(3) == 4

    fun looksLikeGzip(head: ByteArray): Boolean = head.size >= 2 && head.at(0) == GZIP_ID1 && head.at(1) == GZIP_ID2

    /**
     * A `{` or `[` after an optional UTF-8 byte order mark and any spaces, tabs and carriage returns. A newline is not
     * skipped on purpose: 0x0A is also the tag of the first manga in a Mihon backup.
     */
    fun looksLikeJson(head: ByteArray): Boolean {
        var i = if (head.size >= 3 && head.at(0) == 0xEF && head.at(1) == 0xBB && head.at(2) == 0xBF) 3 else 0
        while (i < head.size && (head.at(i) == ' '.code || head.at(i) == '\t'.code || head.at(i) == '\r'.code)) i++
        return i < head.size && (head.at(i) == BRACE || head.at(i) == BRACKET)
    }

    private fun ByteArray.at(index: Int): Int = this[index].toInt() and 0xFF
}
