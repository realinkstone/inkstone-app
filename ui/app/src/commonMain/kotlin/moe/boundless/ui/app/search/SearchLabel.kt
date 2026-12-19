package moe.boundless.ui.app.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A line of text a rule decided on, kept as a resource and its arguments so a plain test can check it and the view can still
 * translate it. A rule never builds the final string: the view calls [text].
 */
@Immutable
internal sealed interface SearchLabel {
    /** A string resource. Each argument is a String, an Int or another label, which is resolved first. */
    data class Text(
        val res: StringResource,
        val args: List<Any> = emptyList(),
    ) : SearchLabel

    /** A plural resource for [count], which is also its only argument. */
    data class Count(
        val res: PluralStringResource,
        val count: Int,
    ) : SearchLabel

    /** Words that are not ours to translate: what a source said, as it said it. */
    data class Plain(
        val words: String,
    ) : SearchLabel
}

/** The words of this label in the language of the device. */
@Composable
internal fun SearchLabel.text(): String =
    when (this) {
        is SearchLabel.Text -> {
            val resolved = Array<Any>(args.size) { index -> args[index].let { if (it is SearchLabel) it.text() else it } }
            stringResource(res, *resolved)
        }

        is SearchLabel.Count -> {
            pluralStringResource(res, count, count)
        }

        is SearchLabel.Plain -> {
            words
        }
    }
