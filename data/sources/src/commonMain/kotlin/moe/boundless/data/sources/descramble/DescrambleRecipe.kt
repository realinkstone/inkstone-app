package moe.boundless.data.sources.descramble

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * What a source hands the app to put one page back in order, worked out by its own script (a key from a reply, a hash in an address,
 * a table) and applied here natively: an optional repeating XOR over the downloaded bytes, then an optional shuffle of tiles on the
 * decoded picture. It carries no code and no address, so the worst a hostile source can do with it is shuffle tiles of its own picture.
 *
 * Tile `d` of the result is tile `order[d]` of the scrambled picture, both counted row by row from the top left. A tile is
 * `floor(width / cols)` by `floor(height / rows)` pixels; the strip left over on the right and at the bottom stays where it is. With a
 * [cropWidth] and [cropHeight] the picture is first cut to that size from the top left, for schemes that work on a multiple. With
 * [cropToTiles] the leftover strips are dropped instead, and a tile may be mirrored as it is drawn ([flips]).
 */
internal class DescrambleRecipe(
    val xorKey: ByteArray?,
    val cols: Int,
    val rows: Int,
    val order: IntArray?,
    val cropWidth: Int?,
    val cropHeight: Int?,
    /** Entry `d` says how tile `d` is mirrored as it is drawn: 1 left to right, 2 top to bottom, 3 both. Null for none. */
    val flips: IntArray? = null,
    /** The result is exactly the grid of whole tiles, the strips the tiles do not cover dropped, instead of keeping them. */
    val cropToTiles: Boolean = false,
) {
    val hasTiles: Boolean get() = order != null

    /** The canonical text the recipe travels as through an [moe.boundless.core.images.ImageRef], so equal recipes cache alike. */
    @OptIn(ExperimentalEncodingApi::class)
    fun encode(): String =
        buildJsonObject {
            xorKey?.let { put("xor", Base64.encode(it)) }
            if (order != null) {
                put("cols", cols)
                put("rows", rows)
                put("order", buildJsonArray { order.forEach { add(JsonPrimitive(it)) } })
                cropWidth?.let { put("cropWidth", it) }
                cropHeight?.let { put("cropHeight", it) }
                flips?.let { f -> put("flips", buildJsonArray { f.forEach { add(JsonPrimitive(it)) } }) }
                if (cropToTiles) put("cropTiles", true)
            }
        }.toString()

    companion object {
        /** The most tiles one page may be cut into. */
        const val MAX_TILES = 1024

        /** The longest XOR key, in bytes. */
        const val MAX_KEY_BYTES = 1024

        private val json = Json

        /**
         * The recipe a source's `descramble` object describes (`{xor: {key}, tiles: {cols, rows, order, crop: {width, height}}}`), or null
         * when it is not a recipe this app will run: an order that is not a permutation of every tile, too many tiles, a key too long, a
         * crop with one side only, or a value of the wrong type. A recipe with neither layer is null too.
         */
        @OptIn(ExperimentalEncodingApi::class)
        fun fromSource(source: JsonObject): DescrambleRecipe? {
            var key: ByteArray? = null
            (source["xor"] as? JsonObject)?.let { xor ->
                val text = (xor["key"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
                key = runCatching { Base64.decode(text) }.getOrNull()?.takeIf { it.isNotEmpty() && it.size <= MAX_KEY_BYTES } ?: return null
            }
            var cols = 0
            var rows = 0
            var order: IntArray? = null
            var cropW: Int? = null
            var cropH: Int? = null
            var flips: IntArray? = null
            var cropTiles = false
            (source["tiles"] as? JsonObject)?.let { tiles ->
                cols = (tiles["cols"] as? JsonPrimitive)?.intOrNull ?: return null
                rows = (tiles["rows"] as? JsonPrimitive)?.intOrNull ?: return null
                val raw = tiles["order"] as? JsonArray ?: return null
                order = IntArray(raw.size) { (raw[it] as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull ?: return null }
                val crop = tiles["crop"]
                if (crop is JsonObject) {
                    cropW = (crop["width"] as? JsonPrimitive)?.intOrNull ?: return null
                    cropH = (crop["height"] as? JsonPrimitive)?.intOrNull ?: return null
                } else if (crop is JsonPrimitive && crop !is JsonNull) {
                    // `crop: true` cuts the result to the grid of whole tiles.
                    cropTiles = crop.booleanOrNull ?: return null
                } else if (crop != null && crop !is JsonNull) {
                    return null
                }
                val rawFlips = tiles["flips"]
                if (rawFlips != null && rawFlips !is JsonNull) {
                    val list = rawFlips as? JsonArray ?: return null
                    flips = IntArray(list.size) { (list[it] as? JsonPrimitive)?.takeIf { p -> !p.isString }?.intOrNull ?: return null }
                }
            }
            if (key == null && order == null) return null
            return build(key, cols, rows, order, cropW, cropH, flips, cropTiles)
        }

        /** The recipe [encode] wrote, or null for text that is not one or fails the same checks. */
        @OptIn(ExperimentalEncodingApi::class)
        fun parse(text: String): DescrambleRecipe? {
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            val key = (obj["xor"] as? JsonPrimitive)?.contentOrNull?.let { runCatching { Base64.decode(it) }.getOrNull() ?: return null }
            val raw = obj["order"] as? JsonArray
            val order = raw?.let { a -> IntArray(a.size) { (a[it] as? JsonPrimitive)?.intOrNull ?: return null } }
            val cols = (obj["cols"] as? JsonPrimitive)?.intOrNull ?: 0
            val rows = (obj["rows"] as? JsonPrimitive)?.intOrNull ?: 0
            val cw = (obj["cropWidth"] as? JsonPrimitive)?.intOrNull
            val ch = (obj["cropHeight"] as? JsonPrimitive)?.intOrNull
            val flips = (obj["flips"] as? JsonArray)?.let { a -> IntArray(a.size) { (a[it] as? JsonPrimitive)?.intOrNull ?: return null } }
            val cropTiles = (obj["cropTiles"] as? JsonPrimitive)?.booleanOrNull == true
            if (key == null && order == null) return null
            return build(key, cols, rows, order, cw, ch, flips, cropTiles)
        }

        private fun build(
            key: ByteArray?,
            cols: Int,
            rows: Int,
            order: IntArray?,
            cropW: Int?,
            cropH: Int?,
            flips: IntArray? = null,
            cropTiles: Boolean = false,
        ): DescrambleRecipe? {
            if (key != null && (key.isEmpty() || key.size > MAX_KEY_BYTES)) return null
            if (order != null) {
                if (cols < 1 || rows < 1 || cols.toLong() * rows > MAX_TILES || order.size != cols * rows) return null
                val seen = BooleanArray(order.size)
                for (entry in order) {
                    if (entry !in order.indices || seen[entry]) return null
                    seen[entry] = true
                }
            }
            if ((cropW == null) != (cropH == null)) return null
            if (cropW != null && cropH != null && (cropW < 1 || cropH < 1 || order == null)) return null
            if (flips != null && (order == null || flips.size != order.size || flips.any { it !in 0..3 })) return null
            if (cropTiles && (order == null || cropW != null)) return null
            return DescrambleRecipe(key, cols, rows, order, cropW, cropH, flips, cropTiles)
        }
    }
}
