package moe.boundless.desktop.ui.storage

import moe.boundless.desktop.ui.common.Tr

/** The words the desktop adds to the Storage page: the folders of this install. */
internal object StorageText {
    val FOLDERS: String get() = Tr.t("Folders")
    val FOLDER_FAILED: String get() = Tr.t("The folder could not be opened.")
    val FOLDER_DATA: String get() = Tr.t("Library and settings")
    val FOLDER_DOWNLOADS: String get() = Tr.t("Downloaded chapters")
    val FOLDER_IMPORTS: String get() = Tr.t("Imported titles")
    val FOLDER_CACHE: String get() = Tr.t("Reading cache")
    val FOLDER_BACKUPS: String get() = Tr.t("Automatic backups")
    val FOLDER_LOGS: String get() = Tr.t("Logs")
}
