package moe.boundless.data.backup.format

import moe.boundless.core.model.backup.BackupContents
import moe.boundless.core.model.backup.BackupSections
import moe.boundless.data.backup.json.JsonKind
import moe.boundless.data.backup.json.JsonTokenizer

/**
 * The inventory pass: walks the whole payload once, building nothing but counts, so the sections dialog can be filled and
 * a damaged file fails before any restore starts. A repeated top level key is read as Dart reads it, the last one winning.
 */
internal object InventoryScanner {
    private const val MAX_NOTES = 1_000

    /** The inventory of the payload [t] is at the start of, or null when it is JSON but not an object. */
    fun scan(t: JsonTokenizer): BackupInventory? {
        if (t.peekKind() != JsonKind.Object) {
            t.skipValue()
            t.endDocument()
            return null
        }
        val scan = Scan()
        t.beginObject()
        var index = 0
        while (t.hasNext()) {
            val name = t.nextName()
            scan.member(t, name, index++)
        }
        t.endObject()
        t.endDocument()
        return scan.build()
    }

    private class Scan {
        val kinds = LinkedHashMap<String, JsonKind>()
        val lastIndex = HashMap<String, Int>()
        val sizes = LinkedHashMap<String, Int>()
        val storeKeys = LinkedHashSet<String>()
        val notes = ArrayList<String>()
        var version: Int? = null
        var versionText = "null"
        var exportedAt: String? = null
        var importSource: String? = null
        var kmpFormat: Int? = null
        var banked = 0L
        var firstHistory: Map<String, JsonKind> = emptyMap()
        var firstLibrary: Map<String, JsonKind> = emptyMap()

        fun member(
            t: JsonTokenizer,
            name: String,
            index: Int,
        ) {
            val kind = t.peekKind()
            kinds[name] = kind
            lastIndex[name] = index
            when (name) {
                PayloadKeys.VERSION -> readVersion(t, kind)
                PayloadKeys.EXPORTED_AT -> exportedAt = textOrSkip(t, kind)
                PayloadKeys.IMPORT_SOURCE -> importSource = textOrSkip(t, kind)
                PayloadKeys.IMPORT_NOTES -> readNotes(t, kind)
                PayloadKeys.STORES -> readStores(t, kind)
                PayloadKeys.BOUNDLESS_KMP -> readKmp(t, kind)
                PayloadKeys.LIBRARY -> firstLibrary = count(t, kind, name, sample = true)
                PayloadKeys.HISTORY -> firstHistory = count(t, kind, name, sample = true)
                else -> if (BackupSections.ofPayloadKey(name) != null) count(t, kind, name, sample = false) else t.skipValue()
            }
        }

        fun build(): BackupInventory =
            BackupInventory(
                contents = BackupContents(payloadSizes = sizes.toMap(), storeKeys = storeKeys.toSet()),
                version = version,
                versionText = versionText,
                topLevelKinds = kinds.toMap(),
                exportedAtText = exportedAt,
                importSource = importSource,
                notes = notes.toList(),
                kmpFormat = kmpFormat,
                historyBankedMs = banked,
                firstHistoryKinds = firstHistory,
                firstLibraryKinds = firstLibrary,
                lastMemberIndex = lastIndex.toMap(),
            )

        private fun textOrSkip(
            t: JsonTokenizer,
            kind: JsonKind,
        ): String? =
            if (kind == JsonKind.String) {
                t.nextString()
            } else {
                t.skipValue()
                null
            }

        private fun readVersion(
            t: JsonTokenizer,
            kind: JsonKind,
        ) {
            version = null
            versionText =
                when (kind) {
                    JsonKind.Number -> {
                        val text = t.nextNumberText()
                        val whole = text.toLongOrNull()
                        if (whole != null) {
                            if (whole in Int.MIN_VALUE..Int.MAX_VALUE) version = whole.toInt()
                            whole.toString()
                        } else {
                            text.toDoubleOrNull()?.toString() ?: text
                        }
                    }

                    JsonKind.String -> {
                        t.nextString()
                    }

                    JsonKind.Boolean -> {
                        t.nextBoolean().toString()
                    }

                    JsonKind.Null -> {
                        t.nextNull()
                        "null"
                    }

                    JsonKind.Array, JsonKind.Object -> {
                        t.skipValue()
                        if (kind == JsonKind.Array) "a list" else "an object"
                    }
                }
        }

        private fun readNotes(
            t: JsonTokenizer,
            kind: JsonKind,
        ) {
            notes.clear()
            if (kind != JsonKind.Array) return t.skipValue()
            t.beginArray()
            while (t.hasNext()) {
                if (t.peekKind() == JsonKind.String && notes.size < MAX_NOTES) notes.add(t.nextString()) else t.skipValue()
            }
            t.endArray()
        }

        private fun readStores(
            t: JsonTokenizer,
            kind: JsonKind,
        ) {
            storeKeys.clear()
            if (kind != JsonKind.Object) return t.skipValue()
            t.beginObject()
            while (t.hasNext()) {
                val key = t.nextName()
                if (t.peekKind() == JsonKind.Object) storeKeys.add(key) else storeKeys.remove(key)
                t.skipValue()
            }
            t.endObject()
        }

        private fun readKmp(
            t: JsonTokenizer,
            kind: JsonKind,
        ) {
            kmpFormat = null
            banked = 0L
            if (kind != JsonKind.Object) return t.skipValue()
            t.beginObject()
            while (t.hasNext()) {
                val key = t.nextName()
                if (t.peekKind() != JsonKind.Number) {
                    t.skipValue()
                    continue
                }
                val whole = Fields.wholeNumber(t.nextNumberText())
                when (key) {
                    "format" -> kmpFormat = whole?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
                    "historyBankedMs" -> banked = (whole ?: 0L).coerceAtLeast(0L)
                }
            }
            t.endObject()
        }

        // Counts the elements of an array or the members of an object, and for [sample] the kinds of the keys of the first
        // element, which is what a foreign importer claims a file by.
        private fun count(
            t: JsonTokenizer,
            kind: JsonKind,
            name: String,
            sample: Boolean,
        ): Map<String, JsonKind> {
            sizes.remove(name)
            var first: Map<String, JsonKind> = emptyMap()
            when (kind) {
                JsonKind.Array -> {
                    var count = 0
                    t.beginArray()
                    while (t.hasNext()) {
                        if (sample && count == 0 && t.peekKind() == JsonKind.Object) first = kindsOfMembers(t) else t.skipValue()
                        count++
                    }
                    t.endArray()
                    sizes[name] = count
                }

                JsonKind.Object -> {
                    var count = 0
                    t.beginObject()
                    while (t.hasNext()) {
                        t.skipName()
                        t.skipValue()
                        count++
                    }
                    t.endObject()
                    sizes[name] = count
                }

                else -> {
                    t.skipValue()
                }
            }
            return first
        }

        private fun kindsOfMembers(t: JsonTokenizer): Map<String, JsonKind> {
            val result = LinkedHashMap<String, JsonKind>()
            t.beginObject()
            while (t.hasNext()) {
                val key = t.nextName()
                result[key] = t.peekKind()
                t.skipValue()
            }
            t.endObject()
            return result
        }
    }
}
