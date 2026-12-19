package moe.boundless.data.sources.state

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.SourceContentRating

/**
 * The sources installed on this device and the reader's switches on each. Install, update and remove go through
 * [moe.boundless.data.sources.install.SourceInstaller], which also reloads the engine; this is the read side and the
 * switches that need no reload.
 */
public interface InstalledSourceRepository {
    /** Every installed source, pinned first and then in the reader's own order, re-emitted on every change. */
    public val installed: Flow<List<InstalledSource>>

    public suspend fun get(id: String): InstalledSource?

    /**
     * A number that moves on every write, before the write returns, so a reader can keep what [get] gave until it moves. Null when the
     * store cannot tell, and then nothing may be kept.
     */
    public val writeCount: Long? get() = null

    /** The source's JavaScript, kept apart from the listing. Null when the source is not installed. */
    public suspend fun sourceCode(id: String): String?

    public suspend fun setEnabled(
        id: String,
        enabled: Boolean,
    )

    /** Pinned sources list before every unpinned one. */
    public suspend fun setPinned(
        id: String,
        pinned: Boolean,
    )

    public suspend fun setAlwaysIncognito(
        id: String,
        value: Boolean,
    )

    public suspend fun setAllowAllHosts(
        id: String,
        value: Boolean,
    )

    /** Sets, or with null clears, the reader's correction of the source's declared rating. */
    public suspend fun setRatingOverride(
        id: String,
        value: SourceContentRating?,
    )

    /** Pins [feedId] first in the source's sectioned layout, or unpins it if it was pinned. */
    public suspend fun toggleFeedPinned(
        id: String,
        feedId: String,
    )

    /** Applies a manual order. An installed id missing from [orderedIds] keeps its place after the listed ones. */
    public suspend fun setOrder(orderedIds: List<String>)
}

/** The write side the installer uses. Kept apart so a screen can never replace a source's code. */
internal interface InstalledSourceStore : InstalledSourceRepository {
    /**
     * Installs [source] with [sourceCode], or on an existing id replaces the listing fields and the code while keeping
     * the reader's switches and the source's place in the list. One transaction.
     */
    suspend fun upsert(
        source: InstalledSource,
        sourceCode: String,
    )

    /** Removes the row and the code. Settings and state are cleared by the installer. */
    suspend fun delete(id: String)
}
