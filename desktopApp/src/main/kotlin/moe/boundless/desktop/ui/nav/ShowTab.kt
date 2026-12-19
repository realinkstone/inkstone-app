package moe.boundless.desktop.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.shell.DesktopTabs
import moe.boundless.feature.shell.ShellEvent
import moe.boundless.feature.shell.ShellViewModel
import org.koin.core.parameter.parametersOf

/**
 * Brings a tab to the front from a pushed page, the way the sidebar does. The shell holder is the one the window's shell uses, so its
 * request to show the tab also pops every pushed page.
 */
@Composable
internal fun rememberShowTab(): (AppTab) -> Unit {
    val shell = rememberHolder<ShellViewModel>(parameters = { parametersOf(DesktopTabs.DESKTOP_RULES) })
    return remember(shell) { { tab -> shell.onEvent(ShellEvent.SelectTab(tab)) } }
}
