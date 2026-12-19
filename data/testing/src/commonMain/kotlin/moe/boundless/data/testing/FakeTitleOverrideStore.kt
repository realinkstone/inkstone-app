package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.library.TitleOverrides
import moe.boundless.core.preferences.TitleOverrideStore

/** [TitleOverrideStore] a test reads and fills in memory. */
public class FakeTitleOverrideStore : TitleOverrideStore {
    /** The overrides now. */
    public val current: MutableStateFlow<TitleOverrides> = MutableStateFlow(TitleOverrides())

    override val overrides: Flow<TitleOverrides> = current

    override suspend fun update(change: (TitleOverrides) -> TitleOverrides) {
        current.value = change(current.value)
    }
}
