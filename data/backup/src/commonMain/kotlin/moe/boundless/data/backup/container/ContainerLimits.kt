package moe.boundless.data.backup.container

/** The sizes a backup file is held to, so a hostile file cannot exhaust memory or disk. */
internal object ContainerLimits {
    /** The most an encrypted file may hold. The cipher reads it whole, so this bounds the one big array. */
    const val MAX_CONTAINER_BYTES: Long = 256L * 1024 * 1024

    /** The most a gzip file may inflate to. */
    const val MAX_EXPANDED_BYTES: Long = 256L * 1024 * 1024
}
