package moe.boundless.kmp.player.logic

import java.util.Locale

/** Times and speeds as the controls write them. */
internal object TimeFormat {
    /** "1:05" or "1:02:03"; zero for anything that is not a time. */
    fun clock(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0.0) return "0:00"
        val total = seconds.toLong()
        val hours = total / SECONDS_PER_HOUR
        val minutes = total % SECONDS_PER_HOUR / SECONDS_PER_MINUTE
        val secs = total % SECONDS_PER_MINUTE
        return if (hours > 0) "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, secs) else "%d:%02d".format(Locale.ROOT, minutes, secs)
    }

    /** "1.5x", "2x"; null for the normal speed, which the menu names itself. */
    fun speed(value: Float): String? {
        if (value == 1f) return null
        val text = if (value == value.toInt().toFloat()) value.toInt().toString() else value.toString().trimEnd('0')
        return "${text}x"
    }

    private const val SECONDS_PER_MINUTE = 60L
    private const val SECONDS_PER_HOUR = 3600L
}
