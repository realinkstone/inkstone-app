package moe.boundless.core.preferences

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.runDetached

/**
 * Whether Treat This Device as Online is on, readable at once. A network source reads it on every class it reports, and a page
 * turn must never wait for a store, so this follows the setting on its own scope and keeps the last value.
 */
public class AssumeOnline(
    preferences: NetworkPreferences,
    dispatchers: DispatcherProvider,
) {
    private val mutable = MutableStateFlow(false)

    /** The setting now. False until the store has been read. */
    public val enabled: StateFlow<Boolean> = mutable.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + dispatchers.default).launch {
            runDetached(onFailure = {}) { preferences.settings.collect { mutable.value = it.assumeOnline } }
        }
    }
}
