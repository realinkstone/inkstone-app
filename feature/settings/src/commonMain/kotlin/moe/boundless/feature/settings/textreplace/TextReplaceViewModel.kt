package moe.boundless.feature.settings.textreplace

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.presence.HandoffPayloads
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceEngine
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.reader.TextReplaceJson
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.data.sources.state.InstalledSourceRepository
import kotlin.time.Clock

private const val PREVIEW_DELAY_MS = 300L
private const val EXPORT_NAME = "boundless-text-replace-rules.json"
private const val NOTHING_TO_EXPORT = "There are no rules to export."
private const val NOT_A_RULES_FILE = "That file is not a Boundless text replacement rules file."
private const val TOO_LARGE = "That file is too large to be a rules file."
private const val UNREADABLE = "Could not read that file."
private const val EXPORT_FAILED = "Could not export the rules."

/**
 * State holder of the Text Replacement page (the Flutter `TextReplaceRulesScreen`): the find and replace rules for novels, in the
 * order they run and filed by group, the editor's preview, and the rules file going out or coming in. Every change goes through
 * the one document the readers also watch, so an open reader lays its chapter out again as a rule changes.
 */
public class TextReplaceViewModel internal constructor(
    private val rules: TextReplaceRules,
    private val runner: TextReplaceRunner,
    private val sources: InstalledSourceRepository,
    private val clock: Clock,
) : ScreenViewModel<TextReplaceUiState, TextReplaceEvent>() {
    private val mutableState = MutableStateFlow(TextReplaceUiState())
    override val state: StateFlow<TextReplaceUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()
    private var previewing: Job? = null

    init {
        viewModelScope.launch {
            combine(rules.document, sources.installed) { document, installed ->
                val choices =
                    listOf(ReplaceSource(HandoffPayloads.LOCAL_SOURCE_ID, LOCAL_FILES)) + installed.map { ReplaceSource(it.id, it.name) }
                mutableState.update {
                    it.copy(
                        isLoaded = true,
                        groups = document.grouped.map { (name, group) -> TextReplaceGroup(name, group) },
                        total = document.rules.size,
                        on = document.rules.count { rule -> rule.active },
                        sources = choices,
                    )
                }
            }.collect {}
        }
    }

    override fun onEvent(event: TextReplaceEvent) {
        when (event) {
            is TextReplaceEvent.Save -> change { save(it, event.rule) }
            is TextReplaceEvent.SetEnabled -> change { it.setEnabled(event.id, event.enabled, now()) }
            TextReplaceEvent.EnableAll -> change { it.setAllEnabled(true, now()) }
            TextReplaceEvent.DisableAll -> change { it.setAllEnabled(false, now()) }
            is TextReplaceEvent.Move -> change { move(it, event.id, event.earlier) }
            is TextReplaceEvent.Delete -> change { it.remove(event.id, now()) }
            TextReplaceEvent.DeleteAll -> change { it.removeAll(now()) }
            is TextReplaceEvent.Preview -> preview(event.rule, event.sample)
            TextReplaceEvent.Export -> export()
            is TextReplaceEvent.ExportHandled -> exported(event)
            is TextReplaceEvent.Import -> import(event.text)
            is TextReplaceEvent.ImportFailed -> say(if (event.tooLarge) TOO_LARGE else UNREADABLE, error = true)
            is TextReplaceEvent.MessageShown -> mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
        }
    }

    private fun now(): Long = clock.now().toEpochMilliseconds()

    private fun change(edit: (TextReplaceDocument) -> TextReplaceDocument?) {
        viewModelScope.launch {
            var full = false
            rules.update { current ->
                val next = edit(current)
                if (next == null) {
                    full = true
                    current
                } else {
                    next
                }
            }
            if (full) say("You can have up to ${TextReplaceRule.RULES_LIMIT} rules.", error = true)
        }
    }

    private fun save(
        document: TextReplaceDocument,
        rule: TextReplaceRule,
    ): TextReplaceDocument? {
        val at = now()
        val held =
            rule.copy(
                name = rule.name.take(TextReplaceRule.NAME_LIMIT),
                group = rule.group.take(TextReplaceRule.GROUP_LIMIT),
            )
        val known = document.ruleById(held.id)
        if (known != null) return document.update(held.copy(order = known.order), at)
        return document.add(held.copy(id = document.newId(at)), at)
    }

    private fun move(
        document: TextReplaceDocument,
        id: String,
        earlier: Boolean,
    ): TextReplaceDocument {
        val position = document.ordered.indexOfFirst { it.id == id }
        if (position < 0) return document
        return document.move(position, if (earlier) position - 1 else position + 2, now())
    }

    private fun preview(
        rule: TextReplaceRule,
        sample: String,
    ) {
        previewing?.cancel()
        previewing =
            viewModelScope.launch {
                delay(PREVIEW_DELAY_MS)
                val problem = TextReplaceEngine.validate(rule.pattern, rule.isRegex, rule.replacement)
                val result = if (problem == null) runner.preview(sample, rule) else null
                mutableState.update {
                    it.copy(
                        preview =
                            ReplacePreview(
                                text = result?.text ?: sample,
                                timedOut = result?.timedOutRuleIds?.isNotEmpty() == true,
                                ready = true,
                            ),
                    )
                }
            }
    }

    private fun export() {
        viewModelScope.launch {
            val document = rules.document.first()
            if (document.rules.isEmpty()) {
                say(NOTHING_TO_EXPORT)
            } else {
                mutableState.update { it.copy(file = ReplaceExport(ids.next(), EXPORT_NAME, TextReplaceJson.export(document))) }
            }
        }
    }

    private fun exported(event: TextReplaceEvent.ExportHandled) {
        mutableState.update { if (it.file?.id == event.id) it.copy(file = null) else it }
        if (!event.succeeded) say(EXPORT_FAILED, error = true)
    }

    private fun import(text: String) {
        viewModelScope.launch {
            if (text.length > TextReplaceJson.MAX_IMPORT_BYTES) {
                say(TOO_LARGE, error = true)
                return@launch
            }
            val parsed = TextReplaceJson.parseExport(text)
            if (parsed == null) {
                say(NOT_A_RULES_FILE, error = true)
                return@launch
            }
            var added = 0
            var skipped = 0
            rules.update { current ->
                val imported = current.importRules(parsed.rules, now())
                added = imported.added
                skipped = imported.skipped
                imported.document
            }
            val notes =
                listOfNotNull(
                    skipped.takeIf { it > 0 }?.let { "$it already here" },
                    parsed.rejected.takeIf { it > 0 }?.let { "$it not valid" },
                )
            say("Imported $added ${if (added == 1) "rule" else "rules"}${if (notes.isEmpty()) "" else " (${notes.joinToString(", ")})"}.")
        }
    }

    private fun say(
        text: String,
        error: Boolean = false,
    ) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), text, error)) }
    }

    private companion object {
        const val LOCAL_FILES = "Local Files"
    }
}
