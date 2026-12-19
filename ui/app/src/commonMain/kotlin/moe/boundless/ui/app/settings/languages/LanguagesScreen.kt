package moe.boundless.ui.app.settings.languages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.languages_device
import moe.boundless.ui.app.resources.languages_note
import moe.boundless.ui.app.resources.languages_section
import moe.boundless.ui.app.resources.languages_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLanguages
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection
import org.jetbrains.compose.resources.stringResource

/** A language the app offers, named in its own words. */
public class LanguageOption(
    public val id: String,
    public val name: String,
)

/** The id of the row that follows the device's language. */
public const val DEVICE_LANGUAGE_ID: String = "system"

/** The rows of the page: the device's language first, then each language the app comes in, named in its own words. */
@Composable
public fun appLanguageOptions(): List<LanguageOption> =
    listOf(LanguageOption(DEVICE_LANGUAGE_ID, stringResource(Res.string.languages_device))) +
        MintLanguages.map { (tag, name) -> LanguageOption(tag, name) }

/** Test tags of the Languages page. */
public object LanguagesTags {
    public const val SCREEN: String = "languages_screen"

    public fun language(id: String): String = "languages.$id"
}

/** The Languages page in Mint: one row for each language, the chosen one marked. [onPick] applies it; a choice takes hold at once. */
@Composable
public fun LanguagesScreen(
    options: List<LanguageOption>,
    selectedId: String,
    onPick: (String) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var chosen by remember(selectedId) { mutableStateOf(selectedId) }
    MintSettingsPage(
        stringResource(Res.string.languages_title),
        onBack,
        modifier.testTag(LanguagesTags.SCREEN),
        contentPadding,
        animate,
    ) {
        MintSection(stringResource(Res.string.languages_section))
        for (option in options) {
            MintOptionRow(
                option.name,
                option.id == chosen,
                {
                    chosen = option.id
                    onPick(option.id)
                },
                Modifier.testTag(LanguagesTags.language(option.id)),
            )
        }
        MintBody(stringResource(Res.string.languages_note), Modifier.padding(top = 10.dp), MintColors.Dim)
    }
}
