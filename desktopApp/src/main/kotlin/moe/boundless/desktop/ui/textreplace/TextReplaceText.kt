package moe.boundless.desktop.ui.textreplace

import moe.boundless.desktop.ui.common.Tr

/** The words of the Text Replacement page, its rule editor, the source pickers and the rules block of the reading settings. */
internal object TextReplaceText {
    const val TITLE = "Text Replacement"
    const val INTRO =
        "Find text in a novel and show something else instead, such as removing a site's ad line or fixing a name. " +
            "The source and downloaded chapters are never changed. Rules run top to bottom in the order shown. " +
            "Patterns are regular expressions by default, where ^ and \$ match at the start and end of a line and \$1 puts a " +
            "captured group in the replacement."

    const val ADD = "Add Rule"
    const val MORE = "More"
    const val ENABLE_ALL = "Enable All"
    const val DISABLE_ALL = "Disable All"
    const val EXPORT = "Export Rules"
    const val IMPORT = "Import Rules"
    const val DELETE_ALL = "Delete All"
    const val EMPTY_TITLE = "No Rules Yet"
    const val EMPTY_BODY = "Add a rule to clean up the text of the novels you read."
    val DEFAULT_GROUP: String get() = Tr.t("Rules")
    const val DELETE_ALL_TITLE = "Delete All Rules?"
    const val DELETE_ALL_MESSAGE = "Every text replacement rule is removed. This cannot be undone."

    val SAVE_TITLE: String get() = Tr.t("Export the text replacement rules")
    val OPEN_TITLE: String get() = Tr.t("Import text replacement rules")
    val EXPORTED: String get() = Tr.t("The rules were exported.")
    val APPLIES_TEXT: String get() = Tr.t("Text")
    val APPLIES_TITLES: String get() = Tr.t("Titles")
    val APPLIES_BOTH: String get() = Tr.t("Text and Titles")
    val FAILING: String get() = Tr.t("Skipped because it ran too long. Edit it or switch it on to try again.")
    val PLAIN: String get() = Tr.t("Plain text")
    val CHOSEN_SOURCES: String get() = Tr.t("Chosen sources only")
    val EXCLUDED_SOURCES: String get() = Tr.t("Some sources excluded")
    const val EDIT = "Edit rule"
    const val MOVE_UP = "Move up"
    const val MOVE_DOWN = "Move down"
    const val DELETE = "Delete"
    const val ENABLED_SWITCH = "Rule on"

    const val NEW_RULE = "New Rule"
    const val EDIT_RULE = "Edit Rule"
    const val SAVE = "Save"
    const val CANCEL = "Cancel"
    const val NAME = "Name (optional)"
    const val GROUP = "Group (optional)"
    const val GROUP_NOTE = "Rules with the same group sit together."
    const val FIND = "Find"
    const val REPLACE_WITH = "Replace with (leave empty to remove the match)"
    const val REGEX = "Regular Expression"
    const val REGEX_NOTE = "Off matches the text exactly as typed."
    const val APPLY_TEXT = "Apply to Text"
    const val APPLY_TITLES = "Apply to Titles"
    const val APPLY_TITLES_NOTE = "Changes the chapter name shown in the reader, never the stored one."
    const val ENABLED = "Enabled"
    const val ONLY_SOURCES = "Only These Sources"
    const val EXCEPT_SOURCES = "Except These Sources"
    const val EVERY_SOURCE = "Every source"
    const val NONE = "None"
    val NONE_CHOSEN: String get() = Tr.t("None chosen")
    const val TRY_IT = "Try It"
    const val SAMPLE_LABEL = "Sample text"
    const val RESULT = "Result"
    const val SAMPLE = "Chapter 1\nVisit sketchy-site.example for the next chapter.\nThe story begins here."
    const val RUN_EARLIER = "Run Earlier"
    const val RUN_LATER = "Run Later"
    const val DELETE_RULE = "Delete Rule"
    val PROBLEM_SCOPE: String get() = Tr.t("Turn on Apply to Text or Apply to Titles.")
    val PROBLEM_SLOW: String get() = Tr.t("This pattern takes too long to run. Simplify it.")
    const val FILTER_SOURCES = "Filter sources"
    const val NO_SOURCES = "No source matches."
    const val DONE = "Done"
    const val SOURCE_CHOSEN = "Chosen"

    val ROW_EMPTY: String get() = Tr.t("Find and replace text in novels as you read.")
    const val SHEET_APPLY = "Apply Replacement Rules"
    const val SHEET_APPLY_NOTE = "Turn off to read this title as the source wrote it."
    const val SHEET_NONE = "No rule applies to this source yet."
    const val SHEET_MANAGE = "Manage Rules"

    fun deleted(title: String): String = "Deleted \"$title\"."

    fun summary(
        on: Int,
        total: Int,
    ): String = if (total == 1) Tr.f("{0} of {1} rule is on.", on, total) else Tr.f("{0} of {1} rules are on.", on, total)

    fun sourceCount(count: Int): String = if (count == 1) Tr.t("1 source") else Tr.f("{0} sources", count)

    fun removes(pattern: String): String = Tr.f("Removes \"{0}\"", pattern)

    fun replaces(
        pattern: String,
        replacement: String,
    ): String = Tr.f("Replaces \"{0}\" with \"{1}\"", pattern, replacement)

    fun position(
        at: Int,
        of: Int,
    ): String = "Rule $at of $of"

    fun menu(title: String): String = "More actions for $title"
}

/** The test tags of the Text Replacement page and its dialogs. */
internal object TextReplaceTags {
    const val LIST = "textreplace_list"
    const val EMPTY = "textreplace_empty"
    const val ADD = "textreplace_add"
    const val MORE = "textreplace_more"
    const val EDITOR = "textreplace_editor"
    const val SAVE = "textreplace_save"
    const val PATTERN = "textreplace_pattern"
    const val REPLACEMENT = "textreplace_replacement"
    const val SAMPLE = "textreplace_sample"
    const val PREVIEW = "textreplace_preview"
    const val PROBLEM = "textreplace_problem"
    const val INCLUDE = "textreplace_include"
    const val EXCLUDE = "textreplace_exclude"
    const val DELETE = "textreplace_delete"
    const val EARLIER = "textreplace_earlier"
    const val LATER = "textreplace_later"
    const val SOURCES_DONE = "textreplace_sources_done"
    const val SOURCES_FILTER = "textreplace_sources_filter"
    const val SETTINGS_ROW = "reader_settings_text_replace"
    const val SHEET_APPLY = "reader_sheet_replace_apply"
    const val SHEET_MANAGE = "reader_sheet_replace_manage"

    fun rule(id: String): String = "textreplace_rule_$id"

    fun switch(id: String): String = "textreplace_switch_$id"

    fun menu(id: String): String = "textreplace_menu_$id"

    fun source(id: String): String = "textreplace_source_$id"

    fun sheetRule(id: String): String = "reader_sheet_replace_rule_$id"
}
