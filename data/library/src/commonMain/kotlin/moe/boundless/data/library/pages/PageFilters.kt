package moe.boundless.data.library.pages

import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.LibraryProgressFilter
import moe.boundless.core.model.library.LibraryQuery
import moe.boundless.core.model.library.StoredNames

/**
 * The conditions of a statement that narrow it, each as text and the values it binds. Every one is a residual predicate (design
 * 7.2): no index serves it, the planner tests it on each row the sort's index walks, and nothing here hints an index. The source
 * filter is the one that changes the plan, and the planner may then read the picked sources' members from `libraryBySource`.
 */
internal class PageFilters(
    /** The conditions, each ready to be joined with `AND`. */
    val conditions: List<String>,
    val binds: List<Bind>,
) {
    companion object {
        /** The most sources one statement filters by. SQLite binds 999 variables on Android 8, and a pill list is never this long. */
        const val MAX_SOURCES: Int = 200

        /** The most titles found by their display title that one search binds. */
        const val MAX_ALSO: Int = 200

        /** The filters of [query] on the title table aliased [alias]. The Downloaded and Tracked chips are key sets and add none. */
        fun of(
            query: LibraryQuery,
            alias: String = "e",
        ): PageFilters {
            val conditions = ArrayList<String>()
            val binds = ArrayList<Bind>()
            chip(query.progress, alias)?.let { conditions += it }
            sources(query.filters.sourceIds, alias, conditions, binds)
            statuses(query.filters.statuses, alias, conditions, binds)
            contentType(query.filters.contentType, alias, conditions, binds)
            search(query.search, query.alsoMatching, alias, conditions, binds)
            return PageFilters(conditions, binds)
        }

        /** The sources a statement binds for [picked]: the first [MAX_SOURCES] by id, so the cut is the same every time. */
        fun cutSources(picked: Set<String>): List<String> = picked.sorted().take(MAX_SOURCES)

        /** [text] as the body of a `LIKE ... ESCAPE '\'` pattern: the escape character, `%` and `_` mean themselves. */
        fun escapeLike(text: String): String = text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

        private fun chip(
            chip: LibraryProgressFilter,
            alias: String,
        ): String? =
            when (chip) {
                LibraryProgressFilter.Unread -> {
                    "$alias.readCount = 0"
                }

                LibraryProgressFilter.Started -> {
                    "$alias.readCount > 0 AND NOT ($alias.knownChapterCount > 0 AND $alias.readCount >= $alias.knownChapterCount)"
                }

                LibraryProgressFilter.Completed -> {
                    "$alias.knownChapterCount > 0 AND $alias.readCount >= $alias.knownChapterCount"
                }

                LibraryProgressFilter.All, LibraryProgressFilter.Downloaded, LibraryProgressFilter.Tracked -> {
                    null
                }
            }

        private fun sources(
            picked: Set<String>,
            alias: String,
            conditions: MutableList<String>,
            binds: MutableList<Bind>,
        ) {
            val ids = cutSources(picked)
            if (ids.isEmpty()) return
            conditions += "$alias.sourceId IN (${marks(ids.size)})"
            ids.mapTo(binds) { Bind.Text(it) }
        }

        // A status is matched by the word the card shows (LibraryRow.mangaStatus): the picked names against StatusSql.shown, which is
        // libraryStatus in SQL, so a title a tracker knows to be on hiatus is found under Hiatus, as its badge says.
        private fun statuses(
            picked: Set<MangaStatus>,
            alias: String,
            conditions: MutableList<String>,
            binds: MutableList<Bind>,
        ) {
            if (picked.isEmpty()) return
            val names = picked.map { it.name }.sorted()
            conditions += "(${StatusSql.shown(alias)}) IN (${marks(names.size)})"
            names.mapTo(binds) { Bind.Text(it) }
        }

        private fun contentType(
            type: LibraryContentType,
            alias: String,
            conditions: MutableList<String>,
            binds: MutableList<Bind>,
        ) {
            if (type == LibraryContentType.All) return
            val novel = StoredNames.of(SourceMedium.Novel).orEmpty()
            if (type == LibraryContentType.Comics) {
                conditions += "$alias.medium IS NOT ?"
                binds += Bind.Text(novel)
            } else {
                conditions += "$alias.medium IN (?, ?)"
                binds += Bind.Text(novel)
                binds += Bind.Text(StoredNames.of(SourceMedium.Both).orEmpty())
            }
        }

        // The title key is already lower case, and so is the needle, so a plain LIKE finds it whatever LIKE does to case. The titles
        // whose display title holds the text are named by key and found as well; there are few, so the first MAX_ALSO by key bind.
        private fun search(
            text: String,
            also: Set<String>,
            alias: String,
            conditions: MutableList<String>,
            binds: MutableList<Bind>,
        ) {
            val needle = text.trim().lowercase()
            if (needle.isEmpty()) return
            val keys = also.sorted().take(MAX_ALSO)
            if (keys.isEmpty()) {
                conditions += "$alias.titleKey LIKE ? ESCAPE '\\'"
                binds += Bind.Text("%${escapeLike(needle)}%")
            } else {
                conditions += "($alias.titleKey LIKE ? ESCAPE '\\' OR $alias.sourceId || ':' || $alias.mangaId IN (${marks(keys.size)}))"
                binds += Bind.Text("%${escapeLike(needle)}%")
                keys.mapTo(binds) { Bind.Text(it) }
            }
        }

        private fun marks(count: Int): String = List(count) { "?" }.joinToString(", ")
    }
}
