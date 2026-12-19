package moe.boundless.desktop.platform

/** The operating system the desktop app runs on. Windows is the product; the others are for working on it. */
internal enum class HostOs {
    Windows,
    MacOs,
    Linux,
    ;

    companion object {
        /** The OS named by `os.name`, as the JVM reports it. Anything unknown counts as Linux, the least special host. */
        fun of(name: String?): HostOs {
            val lower = name.orEmpty().lowercase()
            return when {
                lower.startsWith("windows") -> Windows
                lower.startsWith("mac") || lower.startsWith("darwin") -> MacOs
                else -> Linux
            }
        }

        /** The OS this process runs on. */
        val current: HostOs by lazy { of(System.getProperty("os.name")) }

        /** Whether the platform's command key is down: Command on a Mac, Control elsewhere. */
        fun command(
            ctrl: Boolean,
            meta: Boolean,
            os: HostOs = current,
        ): Boolean = if (os == MacOs) meta || ctrl else ctrl
    }
}
