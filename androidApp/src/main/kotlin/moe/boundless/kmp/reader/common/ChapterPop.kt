package moe.boundless.kmp.reader.common

import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderUiState

/** How a chapter pops in after another: a little small and clear, springing to full size and a touch past it. */
internal object ChapterPop {
    const val SCALE: Float = 0.94f
    const val DAMPING: Float = 0.68f

    /** The chapter on screen, or null while a state screen stands in for it. A change of it, after the first, pops the new chapter in. */
    fun token(state: ReaderUiState): String? {
        if (state.phase != ReaderPhase.Ready) return null
        return when (val body = state.body) {
            is ReaderBody.Comic -> {
                body.book.chapters
                    .firstOrNull()
                    ?.chapterId
            }

            is ReaderBody.Novel -> {
                body.text.chapterId
            }

            else -> {
                null
            }
        }
    }
}
