package moe.boundless.kmp.reader.platform

/**
 * Keeps the screen on while at least one owner wants it. A window has one flag with no count, so a reader that closes would switch
 * off the lock another owner still needs. Each caller holds a token instead, and the flag follows whether any token is held
 * (the Flutter `WakelockOwners`).
 */
internal class KeepAwakeOwners {
    private val owners = HashSet<String>()

    /** Whether any owner holds the lock. */
    val held: Boolean get() = synchronized(owners) { owners.isNotEmpty() }

    /** Adds [token] and answers whether the lock is now held. */
    fun acquire(token: String): Boolean =
        synchronized(owners) {
            owners.add(token)
            true
        }

    /** Removes [token] and answers whether the lock is still held by someone else. */
    fun release(token: String): Boolean =
        synchronized(owners) {
            owners.remove(token)
            owners.isNotEmpty()
        }

    /** The one set of the process, shared by every reader and by anything else that keeps the screen awake. */
    companion object {
        /** The process wide owners. */
        val Shared: KeepAwakeOwners = KeepAwakeOwners()
    }
}
