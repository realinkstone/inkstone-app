package moe.boundless.core.preferences.reader

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.tts.TtsSettings

/** The reader's read aloud choices: voice, shaping, pauses and what is skipped. One list for the settings page and the listen controller. */
public interface TtsSettingsStore {
    /** The settings now and after every change. */
    public val settings: Flow<TtsSettings>

    /** Applies [change] to the stored settings atomically. */
    public suspend fun update(change: (TtsSettings) -> TtsSettings)
}
