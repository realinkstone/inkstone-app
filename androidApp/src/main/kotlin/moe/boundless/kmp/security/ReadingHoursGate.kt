package moe.boundless.kmp.security

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.security.parental.ReadingHoursViewModel
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.EmptyState
import moe.boundless.kmp.ui.tag
import org.koin.compose.viewmodel.koinViewModel

/**
 * Wraps a whole tab (Browse, Search) and swaps it for a closed state outside the reading-hours window of Parental Controls. It
 * follows the rules, which wake at each edge of the window, so an open tab closes at the minute the window does.
 */
@Composable
internal fun ReadingHoursGate(content: @Composable () -> Unit) {
    val viewModel = koinViewModel<ReadingHoursViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state.isOpen) {
        content()
    } else {
        EmptyState(
            icon = Icons.Outlined.Bedtime,
            title = stringResource(R.string.parental_hours_closed_title),
            body = stringResource(R.string.parental_hours_closed_body),
            modifier = Modifier.tag(HoursTags.CLOSED),
        )
    }
}

/** The test tags of the reading-hours gate. */
internal object HoursTags {
    const val CLOSED = "reading_hours_closed"
}
