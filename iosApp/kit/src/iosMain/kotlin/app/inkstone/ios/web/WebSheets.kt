@file:OptIn(ExperimentalForeignApi::class)

package app.inkstone.ios.web

import kotlinx.cinterop.ExperimentalForeignApi
import platform.UIKit.NSDirectionalEdgeInsetsMake
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIAction
import platform.UIKit.UIBarButtonItem
import platform.UIKit.UIBarButtonSystemItem
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIFontTextStyleFootnote
import platform.UIKit.UILabel
import platform.UIKit.UILayoutConstraintAxisVertical
import platform.UIKit.UINavigationController
import platform.UIKit.UIStackView
import platform.UIKit.UIViewController
import platform.UIKit.modalInPresentation
import platform.UIKit.navigationItem
import platform.UIKit.secondaryLabelColor
import platform.UIKit.systemBackgroundColor
import platform.WebKit.WKWebView

/** What a shown page is for, which decides its title, its words and its buttons. */
internal enum class SheetKind {
    /** A security check the reader finishes. It closes by itself when the check clears. */
    Check,

    /** A page the reader looks at, with a Done button. */
    Page,

    /** A site's login page, with a Done button that reads the cookies. */
    Login,

    /** A player page that needs the viewer before it gives its video. It closes by itself when it does. */
    Player,
}

/** One page for the reader: a web view the run already owns, and how it ends. The sheet only borrows the view. */
internal class SheetSession(
    val kind: SheetKind,
    val host: String,
    val webView: WKWebView,
    val onDone: () -> Unit,
    val onClose: () -> Unit,
) {
    internal var label: UILabel? = null

    /** A line under the bar, such as the login's "No login found yet". Null shows the kind's own instruction. */
    var hint: String? = null
        set(value) {
            field = value
            label?.let { WebSheets.showLine(it, value ?: WebSheets.instruction(kind)) }
        }
}

/**
 * The pages waiting to be shown to the reader. The first is presented as a sheet over whatever is on top; the rest wait for it to
 * close. A run puts a session in and takes it out when it ends. Main queue only.
 */
internal object WebSheets {
    private var queue = emptyList<SheetSession>()
    private var shown: SheetSession? = null
    private var controller: UIViewController? = null
    private var presenting = false
    private var dismissWhenPresented = false

    /** Queues [session] and shows it as soon as nothing else is. */
    fun show(session: SheetSession) {
        queue = queue + session
        next()
    }

    /** Takes [session] away, whether it is showing or waiting. */
    fun hide(session: SheetSession) {
        queue = queue - session
        if (shown !== session) return
        session.label = null
        if (presenting) {
            dismissWhenPresented = true
            return
        }
        dismissShown()
    }

    private fun next() {
        if (shown != null) return
        val session = queue.firstOrNull() ?: return
        val top = topController()
        if (top == null) {
            // Nothing to show it over: the reader cannot see it, which is the same as closing it.
            queue = queue - session
            session.onClose()
            next()
            return
        }
        val sheet = build(session)
        shown = session
        controller = sheet
        presenting = true
        top.presentViewController(sheet, animated = true) {
            presenting = false
            if (dismissWhenPresented) {
                dismissWhenPresented = false
                dismissShown()
            }
        }
        // UIKit refuses a presentation while another one is moving, and then never calls back: treat it as closed.
        if (sheet.presentingViewController == null) {
            presenting = false
            dismissWhenPresented = false
            shown = null
            controller = null
            queue = queue - session
            session.label = null
            session.onClose()
            next()
        }
    }

    private fun dismissShown() {
        val sheet = controller
        shown = null
        controller = null
        if (sheet == null) {
            next()
            return
        }
        sheet.dismissViewControllerAnimated(true) { next() }
    }

    private fun topController(): UIViewController? {
        var top = WebViews.keyWindow()?.rootViewController ?: return null
        while (true) {
            val above = top.presentedViewController ?: break
            if (above.isBeingDismissed()) break
            top = above
        }
        return top
    }

    private fun build(session: SheetSession): UIViewController {
        val content = UIViewController()
        val root = content.view
        root.backgroundColor = UIColor.systemBackgroundColor
        content.navigationItem.title = title(session)
        content.navigationItem.leftBarButtonItem =
            UIBarButtonItem(
                barButtonSystemItem = UIBarButtonSystemItem.UIBarButtonSystemItemClose,
                primaryAction = UIAction.actionWithHandler { _ -> session.onClose() },
            )
        if (session.kind == SheetKind.Page || session.kind == SheetKind.Login) {
            content.navigationItem.rightBarButtonItem =
                UIBarButtonItem(
                    barButtonSystemItem = UIBarButtonSystemItem.UIBarButtonSystemItemDone,
                    primaryAction = UIAction.actionWithHandler { _ -> session.onDone() },
                )
        }

        val line = UILabel()
        line.font = UIFont.preferredFontForTextStyle(UIFontTextStyleFootnote)
        line.textColor = UIColor.secondaryLabelColor
        line.numberOfLines = 0
        val lineBox = UIStackView(arrangedSubviews = listOf(line))
        lineBox.layoutMarginsRelativeArrangement = true
        lineBox.directionalLayoutMargins = NSDirectionalEdgeInsetsMake(LINE_INSET_Y, LINE_INSET_X, LINE_INSET_Y, LINE_INSET_X)
        session.label = line
        showLine(line, session.hint ?: instruction(session.kind))

        // The run's own web view moves in with its page and its progress; a parked one becomes visible and tappable again.
        val web = session.webView
        web.removeFromSuperview()
        web.alpha = 1.0
        web.userInteractionEnabled = true

        val stack = UIStackView(arrangedSubviews = listOf(lineBox, web))
        stack.axis = UILayoutConstraintAxisVertical
        stack.translatesAutoresizingMaskIntoConstraints = false
        root.addSubview(stack)
        NSLayoutConstraint.activateConstraints(
            listOf(
                stack.topAnchor.constraintEqualToAnchor(root.safeAreaLayoutGuide.topAnchor),
                stack.bottomAnchor.constraintEqualToAnchor(root.bottomAnchor),
                stack.leadingAnchor.constraintEqualToAnchor(root.leadingAnchor),
                stack.trailingAnchor.constraintEqualToAnchor(root.trailingAnchor),
            ),
        )

        val navigation = UINavigationController(rootViewController = content)
        // Only Close ends it, so a swipe on the page never closes the sheet by accident.
        navigation.modalInPresentation = true
        return navigation
    }

    internal fun showLine(
        label: UILabel,
        text: String?,
    ) {
        label.text = text
        label.superview?.hidden = text.isNullOrEmpty()
    }

    private fun title(session: SheetSession): String =
        when (session.kind) {
            SheetKind.Check -> "Security check for ${session.host}"
            SheetKind.Login -> "Log in to ${session.host}"
            SheetKind.Page -> session.host
            SheetKind.Player -> "Pass the check to play: ${session.host}"
        }

    internal fun instruction(kind: SheetKind): String? =
        when (kind) {
            SheetKind.Check -> "Finish the check below. This closes by itself when you're done."
            SheetKind.Login -> "Log in on the page below, then tap Done."
            SheetKind.Page -> null
            SheetKind.Player -> "Pass the check below. The episode starts by itself when you have, and this closes."
        }

    /** What a login says when Done found no cookie yet. */
    const val LOGIN_MISSING = "No login found yet. Log in on the page below, then tap Done again."

    private const val LINE_INSET_X = 16.0
    private const val LINE_INSET_Y = 8.0
}
