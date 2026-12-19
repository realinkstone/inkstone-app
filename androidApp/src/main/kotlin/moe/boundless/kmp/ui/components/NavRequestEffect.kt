package moe.boundless.kmp.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import moe.boundless.core.common.NavRequest

/**
 * Performs a screen's navigation request once and tells the screen it is done (ADR 0012). The effect is keyed on the request
 * id, so a recomposition never repeats it and a second request for the same place, which has a new id, is performed again.
 * [perform] and [onHandled] are read when the effect runs, so a lambda that changed after the request arrived still wins.
 */
@Composable
internal fun <D : Any> NavRequestEffect(
    request: NavRequest<D>?,
    onHandled: (Long) -> Unit,
    perform: (D) -> Unit,
) {
    val currentPerform by rememberUpdatedState(perform)
    val currentOnHandled by rememberUpdatedState(onHandled)
    LaunchedEffect(request?.id) {
        if (request != null) handleNavRequest(request, currentPerform, currentOnHandled)
    }
}

/** The effect's body: perform the destination, then acknowledge the request, in that order. */
internal fun <D : Any> handleNavRequest(
    request: NavRequest<D>,
    perform: (D) -> Unit,
    onHandled: (Long) -> Unit,
) {
    perform(request.destination)
    onHandled(request.id)
}
