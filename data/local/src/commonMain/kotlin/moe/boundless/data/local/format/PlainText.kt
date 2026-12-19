package moe.boundless.data.local.format

/**
 * A text or Markdown file as the chapter body. Text is used as it is, since the prose reader already breaks paragraphs on blank
 * lines. Markdown gets one pass that strips the run of marker characters that starts a line (`#`, `*`, `_`, a backtick), and no
 * more: it is not a Markdown reader, so a `*` in the middle of a sentence is left alone rather than guessed at.
 */
public object PlainText {
    public fun text(bytes: ByteArray): String = bytes.decodeToString().removePrefix("﻿")

    public fun markdown(bytes: ByteArray): String = stripMarkers(text(bytes))

    public fun stripMarkers(text: String): String = text.split('\n').joinToString("\n") { it.replaceFirst(LEADING_MARKERS, "") }

    private val LEADING_MARKERS = Regex("^[#*_`]+ ?")
}
