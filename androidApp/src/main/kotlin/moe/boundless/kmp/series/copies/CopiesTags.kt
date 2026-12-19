package moe.boundless.kmp.series.copies

/** Test tags of Also Available From and the All Sources chapter list. */
internal object CopiesTags {
    const val SECTION = "series_copies"
    const val FIND = "series_copies_find"
    const val FIND_AGAIN = "series_copies_find_again"
    const val NOT_FOUND = "series_copies_not_found"
    const val SCOPE = "series_copies_scope"
    const val SCOPE_THIS = "series_copies_scope_this"
    const val SCOPE_ALL = "series_copies_scope_all"
    const val EXTRA = "series_copies_extra"

    fun copy(sourceId: String): String = "series_copy_$sourceId"

    fun row(id: String): String = "series_merged_row_$id"
}
