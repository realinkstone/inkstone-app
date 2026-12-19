package moe.boundless.kmp.player.logic

/** Names and types of the video files the viewer opens from the device. */
internal object LocalVideoNames {
    /** The extensions ExoPlayer reads without help. */
    val EXTENSIONS: List<String> = listOf("mp4", "m4v", "webm", "mkv", "mov", "ts")

    /** The title of a file: its name without the extension. */
    fun title(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        val stem = if (dot > 0 && fileName.length - dot <= MAX_EXTENSION) fileName.substring(0, dot) else fileName
        return stem.replace('_', ' ').trim().ifEmpty { fileName }
    }

    /** Whether a name or a reported media type is a video file this player opens. */
    fun isVideo(
        fileName: String?,
        mimeType: String?,
    ): Boolean {
        if (mimeType?.startsWith("video/") == true) return true
        val extension = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
        return extension in EXTENSIONS
    }

    private const val MAX_EXTENSION = 5
}
