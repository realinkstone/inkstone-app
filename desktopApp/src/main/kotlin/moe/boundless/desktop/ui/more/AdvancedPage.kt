package moe.boundless.desktop.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import moe.boundless.desktop.resilience.RenderMode
import moe.boundless.desktop.resilience.RenderPreference
import moe.boundless.desktop.resilience.RenderSetting
import moe.boundless.desktop.resilience.Resilience
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.Tr
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSection

/** The words of the Advanced page. */
internal object AdvancedText {
    val TITLE: String get() = Tr.t("Advanced")
    val RENDERING: String get() = Tr.t("Rendering")
    val AUTOMATIC: String get() = Tr.t("Automatic")
    const val AUTOMATIC_SUMMARY =
        "Draw with the graphics card. If Reader closes unexpectedly, it switches to compatibility mode by itself."
    val COMPATIBILITY: String get() = Tr.t("Always compatibility mode")
    val COMPATIBILITY_SUMMARY: String get() =
        Tr.t(
            "Draw with the processor only. A little slower, but it works when a graphics driver crashes the app.",
        )
    val NOTE: String get() =
        Tr.t(
            "The choice applies the next time Inkstone starts. Choosing Automatic again tries the graphics card after a crash.",
        )
    val SAVED: String get() = Tr.t("Saved. It applies the next time Inkstone starts.")
    val NOT_SAVED: String get() = Tr.t("The choice could not be saved.")

    /** The line under the choices: what this run does, and what the next one will. */
    fun status(
        thisRun: String,
        setting: RenderSetting,
    ): String =
        buildString {
            append(thisRun)
            if (setting.afterCrash && setting.preference == RenderPreference.Automatic) {
                append(" Automatic stays in compatibility mode until you choose it again.")
            }
        }
}

/** Advanced: how the window is drawn, for a PC whose graphics driver closes the app. */
@Composable
internal fun AdvancedScreen() {
    val notices = LocalNotices.current
    val session = Resilience.current
    var setting by remember { mutableStateOf(session?.settings?.read() ?: RenderSetting()) }
    val choose: (RenderPreference) -> Unit = { preference ->
        if (session != null && Resilience.choose(session, preference)) {
            setting = RenderSetting(preference, afterCrash = false)
            notices(AdvancedText.SAVED)
        } else {
            notices(AdvancedText.NOT_SAVED)
        }
    }
    SettingsMintPage { padding, animate, onBack ->
        MintSettingsPage(AdvancedText.TITLE, onBack, contentPadding = padding, animate = animate) {
            MintSection(AdvancedText.RENDERING)
            MintBody(AdvancedText.NOTE, color = MintColors.Dim)
            MintOptionRow(
                AdvancedText.AUTOMATIC,
                setting.preference == RenderPreference.Automatic,
                { choose(RenderPreference.Automatic) },
                note = AdvancedText.AUTOMATIC_SUMMARY,
            )
            MintOptionRow(
                AdvancedText.COMPATIBILITY,
                setting.preference == RenderPreference.Compatibility,
                { choose(RenderPreference.Compatibility) },
                note = AdvancedText.COMPATIBILITY_SUMMARY,
            )
            MintBody(AdvancedText.status(session?.let { RenderMode.describe(it.decision) } ?: "", setting), color = MintColors.Body)
        }
    }
}
