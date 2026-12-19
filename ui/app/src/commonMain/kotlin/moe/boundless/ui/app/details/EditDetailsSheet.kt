package moe.boundless.ui.app.details

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.TitleDetails
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.details_cancel
import moe.boundless.ui.app.resources.details_clear
import moe.boundless.ui.app.resources.details_content_rating
import moe.boundless.ui.app.resources.details_display_title
import moe.boundless.ui.app.resources.details_rating_default
import moe.boundless.ui.app.resources.details_rating_mature
import moe.boundless.ui.app.resources.details_rating_note
import moe.boundless.ui.app.resources.details_rating_unrestricted
import moe.boundless.ui.app.resources.details_save
import moe.boundless.ui.app.resources.details_title
import moe.boundless.ui.app.resources.details_title_note
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Edit Details sheet, shared by every platform's tests. */
public object DetailsTags {
    public const val SHEET: String = "details_sheet"
    public const val TITLE_FIELD: String = "details_title_field"
    public const val TITLE_CLEAR: String = "details_title_clear"
    public const val SAVE: String = "details_save"
    public const val CANCEL: String = "details_cancel"

    /** The tag of the rating choice for [rating], or the default one for null. */
    public fun rating(rating: ContentRating?): String = "details_rating_${rating?.name?.lowercase() ?: "default"}"
}

/**
 * Edit Details: the display title and the content rating the reader gives one title on this device. Nothing is saved until Save; the
 * title as the source calls it is never changed. The field shows the original as its hint, Clear empties it, and the rating can only
 * be raised. A sheet from the foot of a phone, a centred panel on a wide window.
 */
@Composable
public fun EditDetailsSheet(
    details: TitleDetails,
    onSave: (title: String, rating: ContentRating?) -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean = true,
) {
    // The rating is kept by name so the choice survives a rotation.
    var title by rememberSaveable { mutableStateOf(details.title) }
    var ratingName by rememberSaveable { mutableStateOf(details.rating?.name) }
    val rating = ratingName?.let { name -> ContentRating.entries.firstOrNull { it.name == name } }
    val save = { onSave(title, rating) }
    val default = stringResource(Res.string.details_rating_default)
    val mature = stringResource(Res.string.details_rating_mature)
    val unrestricted = stringResource(Res.string.details_rating_unrestricted)
    val choices = remember(details.ratingChoices) { listOf<ContentRating?>(null) + details.ratingChoices }
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(DetailsTags.SHEET),
        title = stringResource(Res.string.details_title),
        animate = animate,
        headerActions = {
            MintTextAction(stringResource(Res.string.details_cancel), onDismiss, Modifier.testTag(DetailsTags.CANCEL), tone = MintTone.Dim)
            MintTextAction(stringResource(Res.string.details_save), save, Modifier.testTag(DetailsTags.SAVE), tone = MintTone.Accent)
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 16.dp)) {
            MintTextField(
                value = title,
                onValueChange = { title = it.take(TitleOverrides.TITLE_LIMIT) },
                label = stringResource(Res.string.details_display_title),
                placeholder = details.originalTitle,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                fieldModifier = Modifier.testTag(DetailsTags.TITLE_FIELD),
                trailing =
                    if (title.isEmpty()) {
                        null
                    } else {
                        {
                            MintTextAction(
                                stringResource(Res.string.details_clear),
                                { title = "" },
                                Modifier.testTag(DetailsTags.TITLE_CLEAR),
                                tone = MintTone.Accent,
                            )
                        }
                    },
            )
            MonoLabel("${title.length} / ${TitleOverrides.TITLE_LIMIT}", Modifier.align(Alignment.End).padding(top = 6.dp))
            Note(stringResource(Res.string.details_title_note))
            MonoLabel(
                stringResource(Res.string.details_content_rating),
                Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() },
            )
            MintChoices(
                options = choices,
                selected = rating,
                label = {
                    when (it) {
                        ContentRating.Mature -> mature
                        ContentRating.Restricted -> unrestricted
                        else -> default
                    }
                },
                onSelect = { ratingName = it?.name },
                optionModifier = { Modifier.testTag(DetailsTags.rating(it)) },
            )
            Note(stringResource(Res.string.details_rating_note))
        }
    }
}

@Composable
private fun Note(text: String) {
    val fonts = LocalMintFonts.current
    BasicText(
        text,
        Modifier.padding(top = 8.dp, bottom = 4.dp),
        style = MintType.body(fonts).copy(color = MintColors.Dim, fontSize = 13.sp, lineHeight = 19.sp),
    )
}
