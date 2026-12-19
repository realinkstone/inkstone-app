package moe.boundless.kmp.player.progress

import android.content.Context
import androidx.core.content.edit
import moe.boundless.kmp.player.logic.ResumePolicy

/**
 * Where the viewer stopped in each episode, for every kind of episode (a source's, a saved copy, a local file), under the same key
 * as a download: `sourceId|mangaId|episodeId`. A few bytes each, kept in preferences.
 */
internal class WatchProgress(
    context: Context,
) {
    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun record(
        key: String,
        position: Double,
        duration: Double,
    ) {
        if (duration <= 0.0 || !position.isFinite()) return
        prefs.edit { putString(key, "$position|$duration") }
    }

    /** Where to start [key]: its last position, or 0 when it was not started or was watched to the end. */
    fun resumeAt(key: String): Double {
        val (position, duration) = read(key) ?: return 0.0
        return ResumePolicy.resumeAt(position, duration)
    }

    /** How much of [key] is watched, 0 to 1. */
    fun watched(key: String): Float {
        val (position, duration) = read(key) ?: return 0f
        return ResumePolicy.watched(position, duration)
    }

    fun forget(key: String) {
        prefs.edit { remove(key) }
    }

    private fun read(key: String): Pair<Double, Double>? {
        val raw = prefs.getString(key, null) ?: return null
        val parts = raw.split('|')
        if (parts.size != 2) return null
        val position = parts[0].toDoubleOrNull() ?: return null
        val duration = parts[1].toDoubleOrNull() ?: return null
        return position to duration
    }

    private companion object {
        const val FILE = "player_progress"
    }
}
