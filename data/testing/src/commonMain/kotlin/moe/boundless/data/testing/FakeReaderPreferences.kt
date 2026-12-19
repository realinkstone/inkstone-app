package moe.boundless.data.testing

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import moe.boundless.core.model.reader.ReaderSettings
import moe.boundless.core.preferences.reader.ReaderPreferences

/** [ReaderPreferences] in memory. [writes] counts the updates that changed something, so a test sees that a no-op wrote nothing. */
public class FakeReaderPreferences(
    initial: ReaderSettings = ReaderSettings(),
) : ReaderPreferences {
    private val state = MutableStateFlow(initial)

    /** When set, every update throws it, as DataStore does when the disk refuses a write. */
    public var failWith: Exception? = null

    /** How many updates changed the settings. */
    public var writes: Int = 0
        private set

    override val settings: Flow<ReaderSettings> = state

    /** The settings now. */
    public val current: ReaderSettings get() = state.value

    override suspend fun update(change: (ReaderSettings) -> ReaderSettings) {
        failWith?.let { throw it }
        val next = change(state.value)
        if (next != state.value) {
            state.value = next
            writes += 1
        }
    }
}
