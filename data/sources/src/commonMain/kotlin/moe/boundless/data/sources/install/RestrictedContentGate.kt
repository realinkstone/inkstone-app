package moe.boundless.data.sources.install

/**
 * Whether the reader has unlocked restricted (adult) sources. The install lock reads this, not the listing filter.
 * Until the content settings slice supplies the real answer the app binds a gate that is always locked.
 */
internal fun interface RestrictedContentGate {
    suspend fun isUnlocked(): Boolean
}
