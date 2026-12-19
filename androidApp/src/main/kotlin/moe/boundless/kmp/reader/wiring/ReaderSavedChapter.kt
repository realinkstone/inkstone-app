package moe.boundless.kmp.reader.wiring

import androidx.compose.runtime.Stable
import androidx.lifecycle.SavedStateHandle
import moe.boundless.core.model.ChapterRef

/**
 * The chapter on screen, kept in the entry's saved state so a process death with the reader open returns to the chapter reached by
 * stepping and not to the one the route opened on. The position inside it comes from the history either way. The key is the route's
 * own argument name, so a fresh entry already holds the route's chapter there and only a step ever changes it.
 */
@Stable
internal class ReaderSavedChapter(
    private val handle: SavedStateHandle,
) {
    /** The chapter to open the holder on: the saved one when there is one, else [route]. */
    fun chapterToOpen(route: ChapterRef): ChapterRef {
        val saved = handle.get<String>(KEY)
        return if (saved.isNullOrEmpty() || saved == route.chapterId) route else route.copy(chapterId = saved)
    }

    /** Keeps [shown], the chapter now on screen, when it is not already the one saved. Nothing before a chapter is on screen. */
    fun remember(
        route: ChapterRef,
        shown: String?,
    ) {
        if (shown.isNullOrEmpty()) return
        val saved = handle.get<String>(KEY) ?: route.chapterId
        if (shown != saved) handle[KEY] = shown
    }

    /** The saved state key. */
    companion object {
        /** The name of the route's chapter argument, which the saved state also answers to. */
        const val KEY: String = "chapterId"
    }
}
