package moe.boundless.desktop.webview

import moe.boundless.desktop.platform.WindowsChrome
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Dimension
import java.awt.Frame
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.WindowConstants

/** Where the windows of the browser meet the rest of the app. */
internal object AppWindows {
    private const val MAIN_TITLE = "Inkstone"

    /** The window of the app, when it is on screen and not minimized. A check only opens a browser for a reader who can see it. */
    fun main(): Frame? =
        Window
            .getWindows()
            .filterIsInstance<Frame>()
            .firstOrNull { it.isShowing && it.title == MAIN_TITLE && (it.extendedState and Frame.ICONIFIED) == 0 }

    fun isVisible(): Boolean = main() != null
}

/**
 * The window a reader sees a page in: a plain window with a bar above the browser that holds a line of help and, for a page or a
 * login, a Done button. Closing it is the reader giving up. Everything here runs on the event thread.
 */
internal class BrowserWindow(
    private val component: Component,
    private val spec: WindowSpec,
    private val dark: () -> Boolean,
    private val onDone: () -> Unit,
    private val onClosed: () -> Unit,
    initialHint: String?,
) {
    private val hint = JLabel(initialHint?.takeIf { it.isNotBlank() } ?: " ")
    private var frame: JFrame? = null

    /** Opens the window in front of the reader, over the middle of the app's own window. */
    fun show() {
        val shown = build()
        frame = shown
        shown.isVisible = true
        WindowsChrome.setDarkTitleBar(shown, dark())
        shown.toFront()
    }

    fun toFront() {
        frame?.toFront()
    }

    fun setHint(text: String?) {
        hint.text = text?.takeIf { it.isNotBlank() } ?: " "
    }

    fun dispose() {
        frame?.dispose()
        frame = null
    }

    private fun build(): JFrame {
        val night = dark()
        val background = if (night) Color(BAR_DARK) else UIManager.getColor("Panel.background") ?: Color.WHITE
        val foreground = if (night) Color(TEXT_DARK) else UIManager.getColor("Label.foreground") ?: Color.BLACK
        val bar =
            JPanel(BorderLayout(BAR_GAP, 0)).apply {
                this.background = background
                border = BorderFactory.createEmptyBorder(BAR_PAD_Y, BAR_PAD_X, BAR_PAD_Y, BAR_PAD_X)
                hint.foreground = foreground
                hint.font = hint.font.deriveFont(LABEL_SIZE)
                add(hint, BorderLayout.CENTER)
                if (spec.kind != WindowKind.Check) {
                    add(
                        JButton(WebViewText.DONE).apply {
                            font = font.deriveFont(LABEL_SIZE)
                            addActionListener { onDone() }
                        },
                        BorderLayout.EAST,
                    )
                }
                preferredSize = Dimension(preferredSize.width, BAR_HEIGHT)
            }
        val main = AppWindows.main()
        return JFrame(titleOf()).apply {
            defaultCloseOperation = WindowConstants.DO_NOTHING_ON_CLOSE
            addWindowListener(
                object : WindowAdapter() {
                    override fun windowClosing(e: WindowEvent) = onClosed()
                },
            )
            runCatching { ImageIO.read(javaClass.getResourceAsStream("/icon.png")) }.getOrNull()?.let { iconImage = it }
            contentPane.background = background
            add(bar, BorderLayout.NORTH)
            add(component, BorderLayout.CENTER)
            val width = ((main?.width ?: DEFAULT_WIDTH) * SHARE).toInt().coerceIn(MIN_WIDTH, MAX_WIDTH)
            val height = ((main?.height ?: DEFAULT_HEIGHT) * SHARE).toInt().coerceIn(MIN_HEIGHT, MAX_HEIGHT)
            setSize(width, height)
            setLocationRelativeTo(main)
        }
    }

    private fun titleOf(): String =
        when (spec.kind) {
            WindowKind.Check -> WebViewText.checkTitle(spec.host)
            WindowKind.Login -> WebViewText.loginTitle(spec.host)
            WindowKind.Page -> spec.host
            WindowKind.Viewer -> WebViewText.viewerTitle(spec.host)
        }

    companion object {
        @Volatile private var looked = false

        /** The native look for the few controls of these windows, set once before the first one is made. */
        fun useSystemLook() {
            if (looked) return
            looked = true
            runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
        }

        private const val DEFAULT_WIDTH = 1180
        private const val DEFAULT_HEIGHT = 780
        private const val MIN_WIDTH = 720
        private const val MIN_HEIGHT = 520
        private const val MAX_WIDTH = 1400
        private const val MAX_HEIGHT = 1000
        private const val SHARE = 0.85
        private const val LABEL_SIZE = 13f
        private const val BAR_HEIGHT = 44
        private const val BAR_GAP = 12
        private const val BAR_PAD_X = 12
        private const val BAR_PAD_Y = 6
        private const val BAR_DARK = 0x1F2024
        private const val TEXT_DARK = 0xE8E8EC
    }
}
