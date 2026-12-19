package moe.boundless.data.library.backup.library

import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.CategoryNames

/** A shelf already here, by the two things a file's shelf is matched on. */
internal class ExistingShelf(
    val id: String,
    val nameKey: String,
)

/** A shelf the restore creates: the file's record, the cleaned name and the id it will have. */
internal class PlannedShelf(
    val id: String,
    val name: String,
    val nameKey: String,
    val record: BackupCategory,
)

/**
 * What a file's shelves become here (backup design 6.3), worked out without writing, so a preview and a merge follow one rule.
 * [remap] sends every file shelf id that is matched or created to the id of the shelf here. [created] is in the order the shelves
 * are appended. [unreadable] counts shelves with no name.
 */
internal class ShelfPlan(
    val created: List<PlannedShelf>,
    val remap: Map<String, String>,
    val unreadable: Int,
) {
    companion object {
        /**
         * Shelves are taken in the stable order of the file's `sortOrder`. A deleted one is dropped. One whose name matches a shelf
         * here, or an earlier one of the file, only gets its id remapped. Any other is created, with the file's id when that is
         * uuid shaped and unused and with a fresh one from [newId] otherwise.
         */
        fun build(
            file: List<BackupCategory>,
            existing: List<ExistingShelf>,
            newId: () -> String,
        ): ShelfPlan {
            val idOfName = HashMap<String, String>(existing.size * 2)
            val usedIds = HashSet<String>(existing.size * 2)
            for (shelf in existing) {
                if (shelf.nameKey !in idOfName) idOfName[shelf.nameKey] = shelf.id
                usedIds += shelf.id
            }
            val created = ArrayList<PlannedShelf>()
            val remap = HashMap<String, String>()
            var unreadable = 0
            for (record in file.sortedBy { it.category.sortOrder }) {
                if (record.deleted) continue
                val name = CategoryNames.clean(record.category.name)
                if (name.isEmpty()) {
                    unreadable++
                    continue
                }
                val key = CategoryNames.key(name)
                val matched = idOfName[key]
                if (matched != null) {
                    remap[record.category.id] = matched
                    continue
                }
                val id = chooseId(record.category.id, usedIds, newId)
                usedIds += id
                idOfName[key] = id
                remap[record.category.id] = id
                created += PlannedShelf(id, name, key, record)
            }
            return ShelfPlan(created, remap, unreadable)
        }

        private fun chooseId(
            fromFile: String,
            used: Set<String>,
            newId: () -> String,
        ): String {
            if (isUuidShaped(fromFile) && fromFile !in used) return fromFile
            var fresh = newId()
            while (fresh in used) fresh = newId()
            return fresh
        }
    }
}

private const val UUID_LENGTH: Int = 36
private val UUID_DASHES: Set<Int> = setOf(8, 13, 18, 23)

/** Whether [text] is written like a uuid: 36 characters, hex digits and dashes after 8, 4, 4 and 4 of them. */
internal fun isUuidShaped(text: String): Boolean {
    if (text.length != UUID_LENGTH) return false
    return text.indices.all { index ->
        val c = text[index]
        if (index in UUID_DASHES) c == '-' else c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
    }
}
