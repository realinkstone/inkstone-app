package moe.boundless.feature.settings.textreplace

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.reader.replace.TextReplaceRule

/** The rules filed under one group name, in the order they run. The unnamed group has the name "". */
public data class TextReplaceGroup(
    val name: String,
    val rules: List<TextReplaceRule>,
)

/** A place a rule can be limited to or kept out of: Local Files or an installed source. */
public data class ReplaceSource(
    val id: String,
    val name: String,
)

/** What the rule being edited does to the sample text, once the preview has run. */
public data class ReplacePreview(
    /** The sample after the rule, or the sample itself when the rule cannot run. */
    val text: String = "",
    /** True when the pattern ran past the preview budget. */
    val timedOut: Boolean = false,
    /** True once a preview has come back for the draft. */
    val ready: Boolean = false,
)

/** A rules file the view is to hand to the platform's share or save sheet. */
public data class ReplaceExport(
    val id: Long,
    val fileName: String,
    val text: String,
)

/** Everything the Text Replacement page shows. */
public data class TextReplaceUiState(
    val isLoaded: Boolean = false,
    /** The rules in run order, filed by group. */
    val groups: List<TextReplaceGroup> = emptyList(),
    val total: Int = 0,
    /** How many rules are on and not skipped for running too long. */
    val on: Int = 0,
    /** Local Files and the installed sources, for the Only These Sources and Except These Sources pickers. */
    val sources: List<ReplaceSource> = emptyList(),
    val preview: ReplacePreview = ReplacePreview(),
    /** The rules file going out, or null. Not named `export`, which is a reserved word of the Objective-C header. */
    val file: ReplaceExport? = null,
    val message: UserMessage? = null,
)

/** What the reader can do on the Text Replacement page. */
public sealed interface TextReplaceEvent {
    /** Adds the rule, or replaces the one with its id. A rule with an empty id is new and gets one. */
    public data class Save(
        val rule: TextReplaceRule,
    ) : TextReplaceEvent

    /** Switches one rule on or off. Switching on clears "skipped because it ran too long". */
    public data class SetEnabled(
        val id: String,
        val enabled: Boolean,
    ) : TextReplaceEvent

    public data object EnableAll : TextReplaceEvent

    public data object DisableAll : TextReplaceEvent

    /** Moves a rule one place earlier or later in the run order. */
    public data class Move(
        val id: String,
        val earlier: Boolean,
    ) : TextReplaceEvent

    public data class Delete(
        val id: String,
    ) : TextReplaceEvent

    /** Deletes every rule. The view confirms first. */
    public data object DeleteAll : TextReplaceEvent

    /** Runs [rule] on [sample] for the Try It box; a newer request replaces one still waiting. */
    public data class Preview(
        val rule: TextReplaceRule,
        val sample: String,
    ) : TextReplaceEvent

    /** Builds the rules file for the share or save sheet. */
    public data object Export : TextReplaceEvent

    /** The view handed the file with this id to the platform, or could not. */
    public data class ExportHandled(
        val id: Long,
        val succeeded: Boolean,
    ) : TextReplaceEvent

    /** Adds the rules of a rules file the view read. */
    public data class Import(
        val text: String,
    ) : TextReplaceEvent

    /** The view could not read the file it was given, or found it too large to be a rules file. */
    public data class ImportFailed(
        val tooLarge: Boolean = false,
    ) : TextReplaceEvent

    /** The view showed the message with this id once. */
    public data class MessageShown(
        val id: Long,
    ) : TextReplaceEvent
}
