package moe.boundless.core.model.backup

/** The names of automatic backups and safety snapshots, and the rule that prunes them (the Flutter `auto_backup.dart`). */
public object SnapshotNames {
    /** The extension of a backup container. */
    public const val EXTENSION: String = "boundlessbk"

    private const val PREFIX: String = "boundless-auto-backup-"
    private const val LEGACY_EXTENSION: String = "json"
    private val lineBreaks: CharArray = charArrayOf('\n', '\r', ' ', ' ')

    /**
     * The name of a snapshot taken at [epochMillis]: `boundless-auto-backup-yyyy-MM-ddTHH-mm-ss-SSS.boundlessbk` in UTC. The
     * name has no zone, and UTC keeps the order of names the order of time across a clock change or a trip.
     */
    public fun autoName(epochMillis: Long): String {
        val time = CivilTime.of(epochMillis)
        val stamp =
            "${CivilTime.yearText(time.year)}-${CivilTime.pad2(time.month)}-${CivilTime.pad2(time.day)}" +
                "T${CivilTime.pad2(
                    time.hour,
                )}-${CivilTime.pad2(time.minute)}-${CivilTime.pad2(time.second)}-${CivilTime.pad3(time.millisecond)}"
        return "$PREFIX$stamp.$EXTENSION"
    }

    /**
     * Whether [name] follows the pattern of this app's own snapshots, as opposed to a file Boundless 2 or the reader left
     * in the same folder. A plain `.json` snapshot from before the container existed counts too.
     */
    public fun isAutoBackupFileName(name: String): Boolean {
        if (!name.startsWith(PREFIX)) return false
        val rest = name.substring(PREFIX.length)
        val extensionLength =
            when {
                rest.endsWith(".$EXTENSION") -> EXTENSION.length + 1
                rest.endsWith(".$LEGACY_EXTENSION") -> LEGACY_EXTENSION.length + 1
                else -> return false
            }
        val stamp = rest.substring(0, rest.length - extensionLength)
        return stamp.isNotEmpty() && stamp.none { it in lineBreaks }
    }

    /**
     * The oldest of this app's own snapshots beyond [keep], by their chronologically sortable names. A [keep] of 0 or less
     * means unlimited, so nothing is pruned, and a file that is not this app's own is never selected.
     */
    public fun filesToPrune(
        names: Iterable<String>,
        keep: Int,
    ): List<String> {
        if (keep <= 0) return emptyList()
        val own = names.filter(::isAutoBackupFileName).sorted()
        return if (own.size <= keep) emptyList() else own.subList(0, own.size - keep)
    }
}
