package moe.boundless.desktop.platform

import java.nio.file.Path
import java.nio.file.Paths

/**
 * Every folder and file the desktop app owns, resolved once from the host. The resolver is the only code that knows where a host
 * keeps a user's data, so a test passes a fake environment and reads where things would go.
 *
 * Windows keeps the data under `%LOCALAPPDATA%\Boundless`. That folder is local to the machine and never roams, which suits a
 * database, and is where an uninstall of a per user install leaves the library alone. A Mac keeps it under `Application Support/Boundless`,
 * which [AppleDataMigration] fills from the SwiftUI app's data on the first run. Linux is for development only.
 */
internal class DesktopPaths(
    /** The folder the app owns. */
    val dataDirectory: Path,
) {
    /** The SQLite file with the library, history and installed sources. */
    val databaseFile: Path = dataDirectory.resolve("boundless.db")

    /** The preferences blobs, one file each. */
    val preferencesDirectory: Path = dataDirectory.resolve("preferences")

    /** The error journal. */
    val logsDirectory: Path = dataDirectory.resolve("logs")

    /** Pictures and pages the app fetched and may fetch again. Safe to delete. */
    val cacheDirectory: Path = dataDirectory.resolve("cache")

    /** Chapters saved for offline reading. */
    val downloadsDirectory: Path = dataDirectory.resolve("downloads")

    /** Held while the app runs, so a second launch hands its link to the first and exits. */
    val instanceLockFile: Path = dataDirectory.resolve("instance.lock")

    /** The port of the running app, which a second launch connects to. */
    val instancePortFile: Path = dataDirectory.resolve("instance.port")

    companion object {
        /** The folder name under the host's data root. */
        const val FOLDER = "Inkstone"

        /**
         * The paths for [os] with [env] as its environment and [home] as the user's home folder. Windows uses `LOCALAPPDATA`, then
         * `USERPROFILE\AppData\Local`, then the home folder, so a stripped environment still has somewhere to write. The variable
         * `BOUNDLESS_DATA_DIR` names the data folder itself and wins over all of that: it lets several builds run side by side.
         */
        fun resolve(
            os: HostOs,
            env: Map<String, String>,
            home: Path,
        ): DesktopPaths {
            env["BOUNDLESS_DATA_DIR"]?.takeIf { it.isNotBlank() }?.let { return DesktopPaths(Paths.get(it)) }
            val root: Path =
                when (os) {
                    HostOs.Windows -> {
                        env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() }?.let(Paths::get)
                            ?: env["USERPROFILE"]?.takeIf { it.isNotBlank() }?.let { Paths.get(it, "AppData", "Local") }
                            ?: home.resolve("AppData").resolve("Local")
                    }

                    HostOs.MacOs -> {
                        home.resolve("Library").resolve("Application Support")
                    }

                    HostOs.Linux -> {
                        env["XDG_DATA_HOME"]?.takeIf { it.isNotBlank() }?.let(Paths::get) ?: home.resolve(".local").resolve("share")
                    }
                }
            // Linux is not a product, so its folder says so.
            val folder = if (os == HostOs.Linux) "$FOLDER Desktop" else FOLDER
            return DesktopPaths(root.resolve(folder))
        }

        /** The paths of this process's host. */
        fun current(): DesktopPaths = resolve(HostOs.current, System.getenv(), Paths.get(System.getProperty("user.home")))
    }
}
