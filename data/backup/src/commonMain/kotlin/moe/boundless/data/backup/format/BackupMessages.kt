package moe.boundless.data.backup.format

/** The sentences a reader sees for a file that is not a backup, the Flutter ones where Flutter had them. */
internal object BackupMessages {
    const val NOT_VALID_JSON: String = "That file is not valid JSON."
    const val NOT_A_BACKUP: String = "That file is not a Boundless backup."
    const val LIMIT: String = "That backup holds more than this app can read."
    const val NO_CIPHER: String = "This device cannot encrypt backups."
    const val CLOSED: String = "The backup file is already finished."
    const val OUT_OF_ORDER: String = "The parts of a backup file are written once each, in order."
    const val NO_HEADER: String = "Write the backup header first."

    /** Dart prints a missing version as `null`. */
    fun unsupportedVersion(shown: String): String =
        "This backup is from a version of Boundless this build doesn't understand (version $shown)."
}
