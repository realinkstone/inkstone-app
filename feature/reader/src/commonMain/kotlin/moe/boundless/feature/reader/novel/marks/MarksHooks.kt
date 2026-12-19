package moe.boundless.feature.reader.novel.marks

import moe.boundless.feature.reader.session.ChapterSteps
import moe.boundless.feature.reader.session.ProgressSink
import moe.boundless.feature.reader.session.StepCause

/**
 * The two places a new body for the marks to be put into becomes known. A controller sees only the events the ones before it
 * leave, and a viewport report never reaches this one, so a chapter change or the first layout of the text would not be heard
 * of. These wrap what the session installed and tell [refresh] after it has done its work; everything passes through unchanged.
 */
internal class SyncingSteps(
    private val inner: ChapterSteps,
    private val refresh: () -> Unit,
) : ChapterSteps {
    override suspend fun step(
        forward: Boolean,
        cause: StepCause,
    ): Boolean {
        val taken = inner.step(forward, cause)
        refresh()
        return taken
    }

    override suspend fun open(
        chapterId: String,
        page: Int?,
    ) {
        inner.open(chapterId, page)
        refresh()
    }

    override suspend fun reload() {
        inner.reload()
        refresh()
    }
}

/**
 * The first report of a body's layout is the first thing that is sent after the holder publishes it, and it reaches the session
 * as `moved`; a landing placed reaches it as `landed`. Both tell [refresh] before they pass on, so the marks are in the state
 * when the renderer first draws.
 */
internal class SyncingProgress(
    private val inner: ProgressSink,
    private val refresh: () -> Unit,
) : ProgressSink by inner {
    override suspend fun moved(
        chapterId: String,
        fraction: Double,
        page: Int?,
        pageCount: Int?,
        chapterRange: Boolean,
    ) {
        refresh()
        inner.moved(chapterId, fraction, page, pageCount, chapterRange)
    }

    override suspend fun landed() {
        refresh()
        inner.landed()
    }
}
