package moe.boundless.desktop.ui.backup

import moe.boundless.desktop.ui.common.Tr

/** The words the desktop adds to the Backup and Restore page. */
internal object BackupText {
    val SAVE_TITLE: String get() = Tr.t("Save the backup")
    val IMPORT_TITLE: String get() = Tr.t("Choose a backup to import")
    val SAVED: String get() = Tr.t("The backup was saved.")
    val SAVE_FAILED: String get() = Tr.t("The backup could not be saved.")
    val IMPORT_FAILED: String get() = Tr.t("The backup could not be read.")
    val SNAPSHOTS_FOLDER: String get() = Tr.t("Open the Snapshots Folder")
    val FOLDER_FAILED: String get() = Tr.t("The folder could not be opened.")
}
