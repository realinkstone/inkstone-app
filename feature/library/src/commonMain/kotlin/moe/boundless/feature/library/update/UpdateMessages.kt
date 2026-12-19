package moe.boundless.feature.library.update

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.library.LibraryUpdateReport
import moe.boundless.core.model.library.NotRunReason

/** The words of a message about a check, in English and not localized (design section 4), after the Flutter Update All snackbar. */
internal object UpdateMessages {
    /** A sentence for the reader and whether it reports a failure. */
    data class Text(
        val text: String,
        val isError: Boolean = false,
    )

    const val EMPTY_LIBRARY: String = "Your library is empty, so there is nothing to check."

    /** What Update All says about [outcome]. */
    fun of(outcome: Outcome<LibraryUpdateReport>): Text =
        when (outcome) {
            is Outcome.Failure -> Text(outcome.error.message, isError = true)
            is Outcome.Success -> Text(about(outcome.value))
        }

    private fun about(report: LibraryUpdateReport): String {
        report.notRun?.let { return notRunSentence(it) }
        val counts =
            buildList {
                add("${report.checked} ${if (report.checked == 1) "title" else "titles"} checked")
                if (report.updated > 0) add("${report.updated} updated")
                if (report.failed > 0) add("${report.failed} failed")
            }
        val notes = skipNotes(report.skippedMissing, report.skippedDisabled, report.skippedUnreachable)
        return (listOf(counts.joinToString(", ")) + notes).joinToString(". ") + "."
    }

    /** One sentence for each reason a check left titles out, for the Update All message. */
    fun skipNotes(
        missing: Int,
        disabled: Int,
        unreachable: Int,
    ): List<String> =
        buildList {
            val missingTitles = count(missing, "title is on a source that is not installed", "titles are on sources that are not installed")
            val disabledTitles = count(disabled, "title is on a source you turned off", "titles are on sources you turned off")
            val unreachableTitles =
                count(
                    unreachable,
                    "title was skipped because its source stopped answering",
                    "titles were skipped because their sources stopped answering",
                )
            if (missing > 0) add(missingTitles)
            if (disabled > 0) add(disabledTitles)
            if (unreachable > 0) add(unreachableTitles)
        }

    // A manual check always starts, so only the empty library reaches a reader today; the rest keep the page honest if that changes.
    private fun notRunSentence(reason: NotRunReason): String =
        when (reason) {
            NotRunReason.EmptyLibrary -> EMPTY_LIBRARY
            NotRunReason.PowerSaving -> "The check waits while Battery Saver or Low Power Mode is on."
            NotRunReason.NoConnection -> "There is no connection to check with."
            NotRunReason.WifiOnly -> "Automatic checks wait for Wi-Fi."
            NotRunReason.UnmeteredOnly -> "Automatic checks wait for a connection that is not metered."
            NotRunReason.AutoCheckOff -> "Automatic checks are off."
            NotRunReason.NotDue -> "The last check is recent enough."
        }

    private fun count(
        n: Int,
        one: String,
        many: String,
    ): String = if (n == 1) "1 $one" else "$n $many"
}
