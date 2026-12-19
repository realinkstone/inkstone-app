package moe.boundless.data.sources.install

/**
 * The gate the app binds until the content settings slice supplies the real answer: restricted sources stay locked, which
 * is what the Flutter app is on a fresh install. The install lock therefore holds from the first run.
 */
internal object LockedRestrictedContentGate : RestrictedContentGate {
    override suspend fun isUnlocked(): Boolean = false
}
