package app.inkstone.ui.app.watch

/** One line of a subtitle file: shown from [startMs] until [endMs]. */
public data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/** Reads SRT, WebVTT and ASS files into cues. Styling is dropped; the words and their timing are kept. */
public object SubtitleCues {
    private val ARROW = Regex("""(\d{1,2}:)?(\d{1,2}):(\d{2})[.,](\d{1,3})\s*-->\s*(\d{1,2}:)?(\d{1,2}):(\d{2})[.,](\d{1,3})""")
    private val TAG = Regex("""<[^>]+>""")
    private val ASS_OVERRIDE = Regex("""\{[^}]*\}""")

    public fun parse(
        text: String,
        offsetMs: Long = 0,
    ): List<SubtitleCue> {
        val body = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        val cues = if (body.contains("[Events]", ignoreCase = true)) ass(body) else timed(body)
        return cues
            .map { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) }
            .filter { it.text.isNotBlank() }
            .sortedBy { it.startMs }
    }

    /** The cues showing at [positionMs], joined into one block. */
    public fun at(
        cues: List<SubtitleCue>,
        positionMs: Long,
    ): String? =
        cues
            .filter { positionMs in it.startMs until it.endMs }
            .joinToString("\n") { it.text }
            .ifEmpty { null }

    // SRT and VTT share the shape: a time line, then text lines up to a blank line.
    private fun timed(body: String): List<SubtitleCue> {
        val out = mutableListOf<SubtitleCue>()
        val lines = body.lines()
        var i = 0
        while (i < lines.size) {
            val match = ARROW.find(lines[i])
            if (match == null) {
                i++
                continue
            }
            val g = match.groupValues
            val start = millis(g[1], g[2], g[3], g[4])
            val end = millis(g[5], g[6], g[7], g[8])
            i++
            val words = mutableListOf<String>()
            while (i < lines.size && lines[i].isNotBlank()) {
                words += lines[i].replace(TAG, "").trim()
                i++
            }
            out += SubtitleCue(start, end, words.joinToString("\n"))
        }
        return out
    }

    private fun ass(body: String): List<SubtitleCue> {
        var format = listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
        val out = mutableListOf<SubtitleCue>()
        for (line in body.lines()) {
            when {
                line.startsWith("Format:", ignoreCase = true) -> {
                    format = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                }

                line.startsWith("Dialogue:", ignoreCase = true) -> {
                    // The text is the last field and may itself hold commas.
                    val fields = line.substringAfter(':').split(',', limit = format.size)
                    if (fields.size < format.size) continue
                    val start = assTime(fields[format.indexOf("start")].trim()) ?: continue
                    val end = assTime(fields[format.indexOf("end")].trim()) ?: continue
                    val words =
                        fields
                            .last()
                            .replace(ASS_OVERRIDE, "")
                            .replace("\\N", "\n")
                            .replace("\\n", "\n")
                            .trim()
                    out += SubtitleCue(start, end, words)
                }
            }
        }
        return out
    }

    private fun assTime(text: String): Long? {
        val parts = text.split(':')
        if (parts.size != 3) return null
        val seconds = parts[2].split('.')
        val h = parts[0].toLongOrNull() ?: return null
        val m = parts[1].toLongOrNull() ?: return null
        val s = seconds[0].toLongOrNull() ?: return null
        val cs =
            seconds
                .getOrNull(1)
                ?.padEnd(2, '0')
                ?.take(2)
                ?.toLongOrNull() ?: 0
        return ((h * 60 + m) * 60 + s) * 1000 + cs * 10
    }

    private fun millis(
        hours: String,
        minutes: String,
        seconds: String,
        fraction: String,
    ): Long {
        val h = hours.removeSuffix(":").toLongOrNull() ?: 0
        val ms = fraction.padEnd(3, '0').toLong()
        return ((h * 60 + minutes.toLong()) * 60 + seconds.toLong()) * 1000 + ms
    }
}
