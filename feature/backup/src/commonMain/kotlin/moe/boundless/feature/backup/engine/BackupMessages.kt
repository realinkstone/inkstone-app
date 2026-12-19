package moe.boundless.feature.backup.engine

/** Sentences the engine authors for the reader. */
internal object BackupMessages {
    const val NOTHING_SELECTED = "Choose something to back up."
    const val NOT_WRITTEN = "The backup file could not be written."

    fun sectionFailed(label: String) = "$label could not be restored."
}
