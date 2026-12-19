package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.navigation.NavLayout
import moe.boundless.core.model.navigation.SidebarPreference
import moe.boundless.core.preferences.NavLayoutPreferences
import moe.boundless.core.preferences.SidebarPreferences

/** In-memory [NavLayoutPreferences]. */
public class FakeNavLayoutPreferences(
    initial: NavLayout = NavLayout(),
) : NavLayoutPreferences {
    private val state = MutableStateFlow(initial)
    override val layout: Flow<NavLayout> = state

    /** The layout now, for a test to read without collecting. */
    public val current: NavLayout get() = state.value

    override suspend fun update(change: (NavLayout) -> NavLayout) {
        state.value = change(state.value)
    }
}

/** In-memory [SidebarPreferences]. */
public class FakeSidebarPreferences(
    initial: SidebarPreference = SidebarPreference.Auto,
    learned: Boolean = false,
) : SidebarPreferences {
    private val chosen = MutableStateFlow(initial)
    private val summoned = MutableStateFlow(learned)
    override val preference: Flow<SidebarPreference> = chosen
    override val summonLearned: Flow<Boolean> = summoned

    /** The preference now, for a test to read without collecting. */
    public val current: SidebarPreference get() = chosen.value

    override suspend fun setPreference(preference: SidebarPreference) {
        chosen.value = preference
    }

    override suspend fun markSummonLearned() {
        summoned.value = true
    }

    private val folded = MutableStateFlow(false)
    override val cinematic: Flow<Boolean> = folded

    override suspend fun setCinematic(on: Boolean) {
        folded.value = on
    }
}
