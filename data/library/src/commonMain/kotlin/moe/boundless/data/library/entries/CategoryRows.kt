package moe.boundless.data.library.entries

import migrations.LibraryCategoryEntity
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode

/**
 * A stored shelf as the domain reads it. The sort mode is the Flutter string, so a mode this build does not know (a backup
 * from a later version) reads as the Library's own sort and keeps working.
 */
internal fun LibraryCategoryEntity.toCategory(): Category =
    Category(
        id = id,
        name = name,
        sortOrder = sortOrder.toInt(),
        updatedAtEpochMillis = updatedAtEpochMillis,
        trackUpdates = trackUpdates != 0L,
        sortMode = CategorySortMode.fromStored(sortMode),
        sortDescending = sortDescending != 0L,
        showInLibrary = showInLibrary != 0L,
    )

/** The stored form of a flag. */
internal fun Boolean.toStored(): Long = if (this) 1L else 0L
