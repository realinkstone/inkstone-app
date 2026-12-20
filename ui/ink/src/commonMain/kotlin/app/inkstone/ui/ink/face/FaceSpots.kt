package app.inkstone.ui.ink.face

import androidx.compose.ui.geometry.Offset
import kotlin.concurrent.Volatile
import kotlin.math.roundToInt

/** Where the app keeps the face spots between launches. Both calls may be slow; neither throws. */
public interface FaceSpotStore {
    public fun load(): ByteArray?

    public fun save(bytes: ByteArray)
}

/** What was found on one cover: the faces, or none, and how wide the picture was that said so. */
internal class Remembered(
    val subject: Subject?,
    val width: Int,
)

/**
 * Where the faces are on covers already seen, kept small so it can live on the device: 8 bytes a cover, at most
 * [PER_SOURCE] covers a source (1 KB), the ones not used for longest going first. A cover is known by a hash of its address,
 * so two addresses can share a slot; the worst that does is a cover framed a little off until it is looked at again.
 *
 * Changed only by [FaceFocus] under its lock. [known] reads from any thread, so every change publishes fresh maps.
 */
internal class FaceSpots {
    private val groups = LinkedHashMap<String, LinkedHashMap<Int, Int>>()

    @Volatile
    private var view: Map<String, Map<Int, Int>> = emptyMap()

    /** Covers changed since the last [encode]. */
    var dirty: Boolean = false
        private set

    fun known(
        group: String,
        key: String,
    ): Remembered? = view[group]?.get(hash(key))?.let(::unpack)

    /** Looks [key] up and marks it used. */
    fun take(
        group: String,
        key: String,
    ): Remembered? {
        val spots = groups[group] ?: return null
        val h = hash(key)
        val packed = spots.remove(h) ?: return null
        spots[h] = packed
        return unpack(packed)
    }

    fun put(
        group: String,
        key: String,
        found: Remembered,
    ) {
        val spots = groups.remove(group) ?: LinkedHashMap()
        groups[group] = spots
        val h = hash(key)
        spots.remove(h)
        spots[h] = pack(found)
        while (spots.size > PER_SOURCE) spots.remove(spots.keys.first())
        while (groups.size > SOURCES) groups.remove(groups.keys.first())
        dirty = true
        view = groups.mapValues { (_, v) -> HashMap(v) }
    }

    fun encode(): ByteArray {
        val out = ArrayList<Byte>(groups.size * (PER_SOURCE * 8 + 16) + 4)
        MAGIC.forEach { out += it }
        for ((name, spots) in groups) {
            val label = name.encodeToByteArray().let { if (it.size > 255) it.copyOf(255) else it }
            out += label.size.toByte()
            label.forEach { out += it }
            out += spots.size.toByte()
            for ((h, packed) in spots) {
                putInt(out, h)
                putInt(out, packed)
            }
        }
        dirty = false
        return out.toByteArray()
    }

    /** Replaces what is held with [bytes]; a file this build cannot read is skipped, never thrown at. */
    fun decode(bytes: ByteArray?) {
        groups.clear()
        if (bytes != null && bytes.size >= MAGIC.size && MAGIC.indices.all { bytes[it] == MAGIC[it] }) {
            var at = MAGIC.size
            while (at < bytes.size) {
                val nameLength = bytes[at].toInt() and 0xFF
                if (at + 1 + nameLength + 1 > bytes.size) break
                val name = bytes.decodeToString(at + 1, at + 1 + nameLength)
                at += 1 + nameLength
                val count = bytes[at].toInt() and 0xFF
                at += 1
                if (at + count * 8 > bytes.size) break
                val spots = LinkedHashMap<Int, Int>()
                repeat(count) {
                    spots[readInt(bytes, at)] = readInt(bytes, at + 4)
                    at += 8
                }
                groups[name] = spots
            }
        }
        dirty = false
        view = groups.mapValues { (_, v) -> HashMap(v) }
    }

    internal companion object {
        const val PER_SOURCE = 128
        const val SOURCES = 200
        private val MAGIC = byteArrayOf(0x49, 0x46, 0x53, 0x31)

        // FNV-1a: the same address always lands in the same slot, on every platform.
        fun hash(key: String): Int {
            var h = 0x811C9DC5.toInt()
            for (c in key) {
                h = h xor c.code
                h *= 0x01000193
            }
            return h
        }

        // One byte each for how many faces, where across, where down and how tall they stand. No faces keeps the picture's width.
        fun pack(found: Remembered): Int {
            val s = found.subject ?: return (found.width / 8).coerceIn(0, 0xFFFF) shl 8

            fun byte(f: Float) = (f.coerceIn(0f, 1f) * 255f).roundToInt()
            return (s.faces.coerceIn(1, 255) shl 24) or (byte(s.at.x) shl 16) or (byte(s.at.y) shl 8) or byte(s.spread)
        }

        fun unpack(packed: Int): Remembered {
            val faces = packed ushr 24
            if (faces == 0) return Remembered(null, ((packed ushr 8) and 0xFFFF) * 8)

            fun frac(shift: Int) = ((packed ushr shift) and 0xFF) / 255f
            return Remembered(Subject(Offset(frac(16), frac(8)), frac(0), faces), 0)
        }

        private fun putInt(
            out: MutableList<Byte>,
            v: Int,
        ) {
            out += (v ushr 24).toByte()
            out += (v ushr 16).toByte()
            out += (v ushr 8).toByte()
            out += v.toByte()
        }

        private fun readInt(
            b: ByteArray,
            at: Int,
        ): Int =
            ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or
                ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)
    }
}

/** Keeps the face spots of covers on the device, so a cover seen before opens framed. */
public object InkFaces {
    /** Reads what [store] holds now, and saves back to it as new covers are framed. Call once, at start. */
    public fun keepIn(store: FaceSpotStore) {
        FaceFocus.keepIn(store)
    }
}
