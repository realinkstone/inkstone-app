package moe.boundless.core.model.backup

/** Which app and format a backup file came from, decided by its content. */
public enum class BackupOrigin {
    /** A file written by the Flutter app. */
    Boundless,

    /** A file written by this app: Flutter's payload plus the `boundlessKmp` object. */
    BoundlessKmp,

    /** A plain `.json` payload of this app from before the container existed. */
    LegacyJson,

    /** A Boundless 2 JSON backup, converted on open. */
    Boundless2,

    /** A Mihon protobuf backup, converted on open. */
    Mihon,

    /** A Paperback archive, converted on open. */
    Paperback,

    /** A Sumizuri backup, packed or plain. */
    Sumizuri,

    /** A Mangayomi backup zip. */
    Mangayomi,
}
