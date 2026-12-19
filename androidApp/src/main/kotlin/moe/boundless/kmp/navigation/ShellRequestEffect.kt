package moe.boundless.kmp.navigation

import androidx.compose.runtime.Composable
import moe.boundless.core.common.NavRequest
import moe.boundless.feature.shell.ShellDestination
import moe.boundless.kmp.ui.components.NavRequestEffect

/**
 * Performs the shell holder's request once and tells the holder it is done. It is called from `AppShell`, above the `NavHost`, and
 * from nowhere else: the `NavHost` composes only the front destination, so an effect inside the tab scaffold would be gone while a
 * pushed page covers it and a link, a shortcut or a notification tap would wait for the reader to back out (design 12.4).
 */
@Composable
internal fun ShellRequestEffect(
    request: NavRequest<ShellDestination>?,
    performer: ShellRequestPerformer,
    onHandled: (Long) -> Unit,
) {
    NavRequestEffect(request = request, onHandled = onHandled, perform = performer::perform)
}
