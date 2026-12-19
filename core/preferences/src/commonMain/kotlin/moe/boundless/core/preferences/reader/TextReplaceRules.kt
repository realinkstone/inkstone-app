package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.reader.replace.TextReplaceDocument

/**
 * The novel text replacement rules and the titles that switched them off, as one document the Reading settings, the Text
 * Replacement page, the reader sheet and the reader itself all read, so a change made in one shows in the others at once. The
 * document keeps the Flutter key `text_replace_rules_store_v1` and its shape, so a backup imports as it is.
 */
public interface TextReplaceRules {
    /** The document now and after every change. Only a real change is published. */
    public val document: Flow<TextReplaceDocument>

    /** Applies [change] to the stored document atomically. A change that returns its input writes nothing. */
    public suspend fun update(change: (TextReplaceDocument) -> TextReplaceDocument)
}
