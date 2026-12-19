package moe.boundless.data.servers.opds

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.encodeUtf8

/** A format an OPDS book comes in, in the order the reader prefers to open it. */
internal enum class OpdsFormat(
    val key: String,
    val label: String,
    val readable: Boolean,
) {
    Stream("pse", "Pages", true),
    Cbz("cbz", "CBZ", true),
    Epub("epub", "EPUB", true),
    Mobi("mobi", "MOBI", true),
    Pdf("pdf", "PDF", true),
    Cbr("cbr", "CBR", false),
    Other("other", "this", false),
    ;

    companion object {
        fun of(link: OpdsLink): OpdsFormat {
            if (link.isStream) return Stream
            val type =
                link.type
                    .lowercase()
                    .substringBefore(';')
                    .trim()
            val path = link.href.substringBefore('?').lowercase()
            val extension = path.substringAfterLast('.', "")
            return when {
                type == "application/epub+zip" || extension == "epub" -> Epub
                type == "application/pdf" || extension == "pdf" -> Pdf
                "mobipocket" in type || "mobi8" in type || "kindle" in type || extension in setOf("mobi", "azw", "azw3", "prc") -> Mobi
                type == "application/vnd.comicbook+zip" || type == "application/x-cbz" || extension == "cbz" -> Cbz
                type == "application/vnd.comicbook-rar" || type == "application/x-cbr" || extension == "cbr" || extension == "rar" -> Cbr
                else -> Other
            }
        }

        fun byKey(key: String): OpdsFormat? = entries.firstOrNull { it.key == key }
    }
}

/** What a title or a chapter of an OPDS catalog needs to be opened again later: the catalog has no address for one entry. */
@Serializable
internal data class OpdsRef(
    /** `b` for a book, `s` for a section that holds books. */
    val k: String,
    val t: String,
    val a: String? = null,
    val s: String? = null,
    /** The thumbnail address and the picture address. */
    val c: String? = null,
    val i: String? = null,
    /** The address of the section. */
    val h: String? = null,
    val l: List<RefLink> = emptyList(),
) {
    val isBook: Boolean get() = k == BOOK

    fun encode(): String =
        codec
            .encodeToString(serializer(), this)
            .encodeUtf8()
            .base64Url()
            .trimEnd('=')

    companion object {
        const val BOOK = "b"
        const val SECTION = "s"
        private const val SUMMARY_IN_ID = 1500
        private val codec = Json { encodeDefaults = false }

        fun decode(id: String): OpdsRef? =
            try {
                id.decodeBase64()?.utf8()?.let { codec.decodeFromString(serializer(), it) }
            } catch (_: SerializationException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }

        fun of(entry: OpdsEntry): OpdsRef? {
            val summary = entry.summary?.take(SUMMARY_IN_ID)
            if (entry.isBook) {
                val links = (entry.acquisitions + listOfNotNull(entry.stream)).map { RefLink(it.rel, it.type, it.href, it.count) }
                return OpdsRef(BOOK, entry.title, entry.author, summary, entry.thumbnail, entry.image, null, links)
            }
            val section = entry.navigation ?: return null
            return OpdsRef(SECTION, entry.title, entry.author, summary, entry.thumbnail, entry.image, section.href)
        }
    }
}

@Serializable
internal data class RefLink(
    val r: String,
    val t: String,
    val h: String,
    val n: Int? = null,
) {
    fun link(): OpdsLink = OpdsLink(r, t, h, null, n)
}
