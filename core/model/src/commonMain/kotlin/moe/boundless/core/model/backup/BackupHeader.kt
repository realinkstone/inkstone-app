package moe.boundless.core.model.backup

/** The envelope of a payload: what is read before any record. */
public data class BackupHeader(
    /** The payload version. Only [FORMAT_VERSION] is accepted, so a header that exists always carries it. */
    val version: Int = FORMAT_VERSION,
    /** When the file was written, or null when the time is missing or unreadable. */
    val exportedAtEpochMillis: Long? = null,
    /** The app a payload was converted from, set by foreign imports only. */
    val importSource: String? = null,
    /** The `boundlessKmp.format` of a file this app wrote, null for a file Flutter wrote. */
    val kmpFormat: Int? = null,
) {
    /** The versions this build writes and reads. */
    public companion object {
        /** The only payload version, as Flutter checks it. */
        public const val FORMAT_VERSION: Int = 1

        /** The `boundlessKmp.format` this build writes. Later changes are additive under it. */
        public const val KMP_FORMAT: Int = 1
    }
}
