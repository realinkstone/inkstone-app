package moe.boundless.feature.reader.rules

import moe.boundless.core.model.reader.ProgressCadence

/** A position to write into the reading history. */
internal data class ProgressWrite(
    val chapterId: String,
    val fraction: Double,
    /** Whether the position may also go to the account now: at most every 45 seconds while the reader keeps moving. */
    val pushToAccount: Boolean,
)

/**
 * When and what a reader writes into the reading history (ported from the progress code of both Flutter readers). It is a plain
 * state machine over the caller's clock: the holder asks [moved] on every viewport change, arms one four second delay when that
 * answers true, and calls [due] when it fires, so a reader that is not moving costs nothing. [flush] writes at once for a
 * hidden app or a closing reader, and [finish] records a finished chapter.
 *
 * A resume has a [seed]: the position it was asked to restore. Until the view has landed there it reads 0, and writing that 0
 * would erase the saved position, so the seed is written in its place until [landed] or a real move.
 */
internal class ProgressTracker {
    private var chapterId: String? = null
    private var fraction: Double = 0.0
    private var seed: Double? = null
    private var seedChapterId: String? = null
    private var lastWrittenChapterId: String? = null
    private var lastWrittenFraction: Double = 0.0
    private var lastPushAt: Long? = null
    private var timerArmed = false

    /** False for a stitched long strip's report without its chapter's range: a share over every chapter in it is not written. */
    var trustworthy: Boolean = true

    /** A chapter opened, its view [at] that share. [seed] is the position to restore, or null for the top. */
    fun open(
        chapterId: String,
        seed: Double?,
        at: Double = 0.0,
    ) {
        this.chapterId = chapterId
        this.fraction = at.coerceIn(0.0, 1.0)
        this.seed = seed
        this.seedChapterId = if (seed == null) null else chapterId
        this.timerArmed = false
    }

    /** The view reached the restored position. */
    fun landed() {
        seed = null
        seedChapterId = null
    }

    /**
     * The viewport moved to [fraction] of [chapterId]. Returns true when the caller should arm the write delay: the position
     * differs enough from the last write and no delay is pending.
     */
    fun moved(
        chapterId: String,
        fraction: Double,
    ): Boolean {
        this.chapterId = chapterId
        this.fraction = fraction.coerceIn(0.0, 1.0)
        if (!trustworthy || timerArmed) return false
        if (!ProgressCadence.shouldWrite(lastWrittenChapterId, lastWrittenFraction, chapterId, this.fraction)) return false
        timerArmed = true
        return true
    }

    /** The write delay fired: the position to write, or null when nothing moved enough or the position is not trustworthy. */
    fun due(now: Long): ProgressWrite? {
        timerArmed = false
        val id = chapterId ?: return null
        if (!trustworthy) return null
        if (!ProgressCadence.shouldWrite(lastWrittenChapterId, lastWrittenFraction, id, fraction)) return null
        return write(id, fraction, now)
    }

    /** The app is hiding or the reader is closing: the position to write now, whether or not it moved. */
    fun flush(now: Long): ProgressWrite? {
        val id = chapterId ?: return null
        if (!trustworthy) return null
        return write(id, fraction, now, forcePush = true)
    }

    /**
     * The chapter on screen when the view stands at 100 percent ([END_SHARE]) and no restore is pending, or null. A reader who gets that
     * far and leaves has read the chapter, as one who steps forward has: the last chapter of a title has no step forward to say so.
     */
    fun reachedEnd(): String? {
        val id = chapterId ?: return null
        return if (trustworthy && seed == null && fraction >= END_SHARE) id else null
    }

    /** [chapterId] was finished (a step forward, the true bottom of the last chapter): record 1.0 for it. */
    fun finish(
        chapterId: String,
        now: Long,
    ): ProgressWrite = write(chapterId, 1.0, now, held = false)

    private fun write(
        id: String,
        wanted: Double,
        now: Long,
        forcePush: Boolean = false,
        held: Boolean = true,
    ): ProgressWrite {
        var value = wanted
        val pending = seed
        if (held && pending != null) {
            if (id == seedChapterId && ProgressCadence.holdsUnlandedSeed(pending, value)) {
                value = pending
            } else {
                seed = null
                seedChapterId = null
            }
        }
        lastWrittenChapterId = id
        lastWrittenFraction = value
        val last = lastPushAt
        val push = forcePush || last == null || now - last >= ProgressCadence.PUSH_INTERVAL_MILLIS
        if (push) lastPushAt = now
        return ProgressWrite(id, value, push)
    }

    private companion object {
        /** The share the reader shows as 100 percent (it rounds): leaving a chapter there counts as having read it. */
        const val END_SHARE = 0.995
    }
}
