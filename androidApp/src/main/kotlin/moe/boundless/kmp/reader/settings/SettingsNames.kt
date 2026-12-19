package moe.boundless.kmp.reader.settings

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import moe.boundless.feature.reader.settings.SettingRow
import java.util.Locale

/**
 * The names of the string resources of the rows. The shared holder gives ids, never sentences, so a title is `reader_settings_<id>`,
 * its hint `<id>_summary`, an option `<id>_<option>` and a section's heading `section_<id>`. `ReaderSettingsStringsTest` walks the
 * state of every page and fails on a name the strings file lacks.
 */
internal object SettingsNames {
    /** The prefix of every name. */
    const val PREFIX: String = "reader_settings_"

    // Read by name, these strings have no R reference for the resource shrinker to see. A format string that holds the prefix is a
    // pattern it does recognise (the documented `img_%1d` case), so a release build should keep every string that starts with it.
    private const val NAME_FORMAT: String = "reader_settings_%s"

    private fun named(key: String): String = String.format(Locale.ROOT, NAME_FORMAT, key)

    /** The title of the row [id]. */
    fun title(id: String): String = named(id)

    /** The title of the row [id] on the quick sheet, where a shorter one may read better. */
    fun sheetTitle(id: String): String = named(id + "_sheet")

    /** The hint of the row [id]. */
    fun summary(id: String): String = named(id + "_summary")

    /** The hint of [row]: the one its holder names, else the row's own. */
    fun hint(row: SettingRow): String =
        when (row) {
            is SettingRow.Toggle -> named(row.hintId ?: (row.id + "_summary"))
            else -> summary(row.id)
        }

    /** The name of [option] of the picker [id]. */
    fun option(
        id: String,
        option: String,
    ): String = named(id + "_" + option)

    /** The heading of the section [id]. */
    fun section(id: String): String = named("section_" + id)

    /** The title of the alert a destructive button asks. */
    fun confirmTitle(id: String): String = named(id + "_confirm_title")

    /** The message of that alert. */
    fun confirmMessage(id: String): String = named(id + "_confirm_message")

    /** The label of its confirm button. */
    fun confirmAction(id: String): String = named(id + "_confirm_action")
}

/** The string called [name], or null while the app has none. A row is never dropped for want of a string. */
@Composable
internal fun rememberSettingText(name: String): String? {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(name, configuration) { textNamed(context.resources, context.packageName, name) }
}

private fun textNamed(
    resources: Resources,
    packageName: String,
    name: String,
): String? {
    val id = resources.getIdentifier(name, "string", packageName)
    return if (id == 0) null else resources.getString(id)
}

/** The title of the row [id], from the sheet's own resource when [sheet] and there is one, else the page's; the id if neither. */
@Composable
internal fun rowTitle(
    id: String,
    sheet: Boolean,
): String {
    val onSheet = rememberSettingText(SettingsNames.sheetTitle(id))
    val title = rememberSettingText(SettingsNames.title(id))
    return (if (sheet) onSheet else null) ?: title ?: id
}

/** The hint of [row], or an empty line if the app has none. */
@Composable
internal fun rowSummary(row: SettingRow): String = rememberSettingText(SettingsNames.hint(row)) ?: ""

/** The name of [option] of the picker [id]; the option id if the app has none. */
@Composable
internal fun optionName(
    id: String,
    option: String,
): String = rememberSettingText(SettingsNames.option(id, option)) ?: option
