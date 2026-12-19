package moe.boundless.core.model

/**
 * The ids of the sources that are the reader's own servers (Komga and later kinds): `server:` and the id of the saved server. A title of
 * one never leaves the device for ours: no share, no cloud library, history or read marks, no comments, no handoff.
 */
public object ServerSourceIds {
    public const val PREFIX: String = "server:"

    /** The source id of the server saved as [configId]. */
    public fun of(configId: String): String = PREFIX + configId

    /** True when [sourceId] names one of the reader's own servers. */
    public fun isServer(sourceId: String?): Boolean = sourceId != null && sourceId.startsWith(PREFIX)

    /** The saved server's id inside [sourceId], or null when it is not a server's. */
    public fun configIdOf(sourceId: String): String? =
        if (isServer(sourceId)) sourceId.removePrefix(PREFIX).takeIf { it.isNotEmpty() } else null
}
