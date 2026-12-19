package moe.boundless.desktop.platform

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg

/** The two registry calls the registration needs, so a test can stand a map in place of the registry of the machine. */
internal interface ProtocolRegistry {
    /** The text value [name] of the key [path] under the current user's hive, or null when the key or the value is missing. */
    fun read(
        path: String,
        name: String,
    ): String?

    /** Writes the text value [name] of the key [path], making the key and the keys above it when they are missing. */
    fun write(
        path: String,
        name: String,
        value: String,
    )
}

/** The registry of Windows, `HKEY_CURRENT_USER`. Writing there needs no administrator. */
internal object CurrentUserRegistry : ProtocolRegistry {
    override fun read(
        path: String,
        name: String,
    ): String? =
        try {
            if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, path, name)) {
                Advapi32Util.registryGetStringValue(WinReg.HKEY_CURRENT_USER, path, name)
            } else {
                null
            }
        } catch (e: RuntimeException) {
            // JNA reports a refused or missing key as a Win32Exception, which is a runtime exception: nothing is registered there.
            null
        }

    override fun write(
        path: String,
        name: String,
        value: String,
    ) {
        if (!Advapi32Util.registryKeyExists(WinReg.HKEY_CURRENT_USER, path)) {
            Advapi32Util.registryCreateKey(WinReg.HKEY_CURRENT_USER, path)
        }
        Advapi32Util.registrySetStringValue(WinReg.HKEY_CURRENT_USER, path, name, value)
    }
}

/** What [ProtocolRegistration.ensure] found and did. */
internal enum class ProtocolOutcome {
    /** The link scheme was missing or pointed at another program, and now points at this app. */
    Registered,

    /** The link scheme already pointed at this app. Nothing was written. */
    AlreadyRegistered,

    /** There is nothing to register: not Windows, or the app runs from the sources and not from its installed launcher. */
    Skipped,

    /** The registry refused the write. The app works without links from a browser. */
    Failed,
}

/**
 * Makes an `inkstone://` link in a browser open this app. The scheme is registered under `HKEY_CURRENT_USER\Software\Classes`,
 * which needs no administrator and belongs to the signed in user alone, and its command is the launcher of the install followed by
 * the link. A second launch hands the link to the window that is already open (see [SingleInstance]), so a link never opens a
 * second app.
 *
 * Registering is done at every start and writes only when something differs, so it is safe to repeat: the first run registers, and
 * a later run repairs a scheme that moved with the install folder or that another program took.
 */
internal class ProtocolRegistration(
    private val registry: ProtocolRegistry = CurrentUserRegistry,
    private val scheme: String = SCHEME,
    private val classesRoot: String = CLASSES_ROOT,
) {
    /** Registers the scheme for the launcher [launcher], or does nothing when [launcher] is not the installed launcher. */
    fun ensure(launcher: String?): ProtocolOutcome {
        if (launcher == null || !isInstalledLauncher(launcher)) return ProtocolOutcome.Skipped
        val base = "$classesRoot\\$scheme"
        val command = "\"$launcher\" \"%1\""
        return try {
            val icon = "\"$launcher\",0"
            val entries =
                listOf(
                    Entry(base, "", "URL:Inkstone"),
                    Entry(base, "URL Protocol", ""),
                    Entry("$base\\DefaultIcon", "", icon),
                    Entry("$base\\shell\\open\\command", "", command),
                )
            val current = entries.all { registry.read(it.path, it.name) == it.value }
            if (current) {
                ProtocolOutcome.AlreadyRegistered
            } else {
                entries.forEach { registry.write(it.path, it.name, it.value) }
                ProtocolOutcome.Registered
            }
        } catch (e: RuntimeException) {
            ProtocolOutcome.Failed
        }
    }

    private class Entry(
        val path: String,
        val name: String,
        val value: String,
    )

    companion object {
        const val SCHEME = "inkstone"
        const val CLASSES_ROOT = "Software\\Classes"

        // Reader.exe since the Windows install was renamed; boundless.exe is an install from before.
        private val LAUNCHER_NAMES = setOf("reader.exe", "boundless.exe")

        /**
         * The launcher of the installed app: `jpackage` passes its path in `jpackage.app-path`. A run from the sources has no such
         * path and its process is `java.exe`, which must never be registered as the handler of a link.
         */
        fun currentLauncher(
            properties: Map<String, String?> = mapOf("jpackage.app-path" to System.getProperty("jpackage.app-path")),
        ): String? = properties["jpackage.app-path"]?.takeIf { it.isNotBlank() }

        /** Whether [path], a Windows path, names the launcher the installer makes: a file called `Reader.exe` (`Boundless.exe` before the rename). */
        fun isInstalledLauncher(path: String): Boolean = path.substringAfterLast('\\').substringAfterLast('/').lowercase() in LAUNCHER_NAMES
    }
}
