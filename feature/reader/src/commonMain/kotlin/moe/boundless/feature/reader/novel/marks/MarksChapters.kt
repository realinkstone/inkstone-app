package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.novel.MarksChapter
import moe.boundless.feature.reader.open.OpenResult

/**
 * The chapters the marks sheet can name and open: the reader's list in reading order, each labelled as the dock labels it
 * (`OpenedState.chapter`: its name, or "Chapter N" by its place in the source's own list when the name is blank). A chapter the
 * reader's skip rules left out is not listed, so its marks read "Chapter unavailable" and do not jump. A chapter id the source
 * repeats is listed once, at its first place, because the sheet keys its rows and its groups by the id. Pure.
 */
internal object MarksChapters {
    fun of(ready: OpenResult.Ready): List<MarksChapter> {
        val rawPlace = HashMap<String, Int>()
        ready.list.rawChapters.forEachIndexed { index, chapter -> if (chapter.id !in rawPlace) rawPlace[chapter.id] = index }
        val seen = HashSet<String>()
        val listed = ArrayList<MarksChapter>(ready.list.chapters.size)
        ready.list.chapters.forEachIndexed { index, chapter ->
            if (seen.add(chapter.id)) listed.add(MarksChapter(chapter.id, chapter.labelAt(rawPlace[chapter.id] ?: index)))
        }
        return listed
    }
}
