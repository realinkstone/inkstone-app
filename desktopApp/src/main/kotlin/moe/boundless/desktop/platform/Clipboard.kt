package moe.boundless.desktop.platform

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Puts text on the clipboard of the system. */
internal fun interface ClipboardWriter {
    /** True when the text is on the clipboard, false when the system would not take it. */
    fun write(text: String): Boolean
}

/** The clipboard of the desktop session. A session without one (a headless run) answers false and never throws. */
internal object SystemClipboard : ClipboardWriter {
    override fun write(text: String): Boolean =
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }.isSuccess
}
