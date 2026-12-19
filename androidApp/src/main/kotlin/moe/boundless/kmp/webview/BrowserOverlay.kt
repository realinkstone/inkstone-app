package moe.boundless.kmp.webview

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkText
import app.inkstone.ui.ink.InkTheme
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel

/**
 * Draws the browser the web view host is showing, full screen over the app, or nothing. A security check closes by itself when it
 * clears; a page or a login has a Done button. Back closes it, which tells the host the reader gave up.
 */
@Composable
internal fun BrowserOverlay(surface: BrowserSurface) {
    val session by surface.current.collectAsStateWithLifecycle()
    val shown = session ?: return
    key(shown) { BrowserPage(shown) }
}

@Composable
private fun BrowserPage(session: BrowserSession) {
    val hint by session.hint.collectAsStateWithLifecycle()
    BackHandler(onBack = session.onClose)
    // Drawn in Inkstone's look, light or dark with the app.
    InkTheme(dark = MaterialTheme.panel.isDark) {
        val c = Ink.colors
        Column(
            Modifier
                .fillMaxSize()
                .background(c.paper)
                .statusBarsPadding()
                .imePadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                InkIconButton(InkIcons.Close, stringResource(R.string.web_close), session.onClose, Modifier.tag(WebTags.CLOSE))
                Spacer(Modifier.width(8.dp))
                BasicText(
                    title(session),
                    style = InkText.title().copy(color = c.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (session.kind != BrowserKind.Check) {
                    InkButton(
                        stringResource(R.string.web_done),
                        session.onDone,
                        Modifier.tag(WebTags.DONE),
                        kind = InkButtonKind.Ghost,
                    )
                }
            }
            val line = hint ?: instruction(session)
            if (line != null) {
                BasicText(
                    line,
                    style = InkText.small().copy(color = c.muted),
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.hairline))
            AndroidView(
                modifier = Modifier.fillMaxSize().tag(WebTags.PAGE),
                factory = { session.webView },
            )
        }
    }
}

@Composable
private fun title(session: BrowserSession): String =
    when (session.kind) {
        BrowserKind.Check -> stringResource(R.string.web_check_title, session.host)
        BrowserKind.Login -> stringResource(R.string.web_login_title, session.host)
        BrowserKind.Page -> session.host
    }

@Composable
private fun instruction(session: BrowserSession): String? =
    when (session.kind) {
        BrowserKind.Check -> stringResource(R.string.web_check_instruction)
        BrowserKind.Login -> stringResource(R.string.web_login_instruction)
        BrowserKind.Page -> null
    }
