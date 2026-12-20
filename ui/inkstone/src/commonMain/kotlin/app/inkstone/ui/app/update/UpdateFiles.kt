package app.inkstone.ui.app.update

import moe.boundless.core.model.updates.ReleaseVersions
import moe.boundless.core.model.updates.UpdateAsset

/** The kind of device an update is for, which decides the file of the release it takes. */
public sealed interface UpdateTarget {
    public data object Windows : UpdateTarget

    public data class Mac(
        val appleSilicon: Boolean,
    ) : UpdateTarget

    /** [arch] as Debian names it: amd64 or arm64. */
    public data class Linux(
        val arch: String,
    ) : UpdateTarget

    /** [abis] in the order the device prefers them, as Android lists them. */
    public data class Android(
        val abis: List<String>,
    ) : UpdateTarget
}

/** Reading a release: which file fits this device, the checksum that vouches for it, and whether it is newer. No network. */
public object UpdateFiles {
    public const val SUMS_NAME: String = "SHA256SUMS.txt"
    private const val SHA256_HEX_LENGTH = 64
    private val sumsLine = Regex("^([0-9a-fA-F]{$SHA256_HEX_LENGTH})\\s+\\*?(.+)$")
    private val trustedHosts = listOf("github.com", "githubusercontent.com")

    /** Whether [candidate] is newer than [current]. The same or an older version never is, so an update never goes back. */
    public fun isNewer(
        candidate: String,
        current: String,
    ): Boolean = candidate.isNotBlank() && current.isNotBlank() && ReleaseVersions.isNewer(candidate, current)

    /** The file of the release that [target] installs, or null when the release has none for it. */
    public fun pick(
        assets: List<UpdateAsset>,
        target: UpdateTarget,
    ): UpdateAsset? {
        val ours = assets.filter { it.name.startsWith("inkstone-", ignoreCase = true) }

        fun ending(suffix: String) = ours.firstOrNull { it.name.endsWith(suffix, ignoreCase = true) }
        return when (target) {
            UpdateTarget.Windows -> {
                ending("-windows-x64.msi")
            }

            is UpdateTarget.Mac -> {
                ending(if (target.appleSilicon) "-macos-apple-silicon.dmg" else "-macos-intel.dmg")
            }

            is UpdateTarget.Linux -> {
                ending("-linux-${target.arch}.deb")
            }

            is UpdateTarget.Android -> {
                target.abis.firstNotNullOfOrNull { abi -> apkTag(abi)?.let { ending("-$it.apk") } } ?: ending("-universal.apk")
            }
        }
    }

    // The word the release uses in an APK's name for each Android ABI.
    private fun apkTag(abi: String): String? =
        when (abi) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a" -> "arm32"
            "x86_64" -> "x86_64"
            else -> null
        }

    /** The checksums of a `sha256sum` file, by file name, in lower case. A `*` before a name and a folder in front of it are dropped. */
    public fun parseSums(text: String): Map<String, String> =
        buildMap {
            for (line in text.lineSequence()) {
                val match = sumsLine.matchEntire(line.trim()) ?: continue
                val name =
                    match.groupValues[2]
                        .trim()
                        .substringAfterLast('/')
                        .substringAfterLast('\\')
                put(name, match.groupValues[1].lowercase())
            }
        }

    /** The checksum [sums] (a `SHA256SUMS.txt`) gives for [name], or null when it lists none. */
    public fun checksumFor(
        sums: String,
        name: String,
    ): String? = parseSums(sums)[name]

    /** Whether [actual] is the checksum [expected], ignoring case. A blank checksum never matches. */
    public fun matches(
        actual: String,
        expected: String,
    ): Boolean = expected.length == SHA256_HEX_LENGTH && actual.equals(expected, ignoreCase = true)

    /** Whether [url] is a secure address on GitHub, where every file of a release lives. */
    public fun isTrustedUrl(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val authority =
            url
                .substring("https://".length)
                .substringBefore('/')
                .substringBefore('?')
                .substringBefore('#')
        if ('@' in authority) return false
        val host = authority.substringBefore(':').lowercase()
        return trustedHosts.any { host == it || host.endsWith(".$it") }
    }
}
