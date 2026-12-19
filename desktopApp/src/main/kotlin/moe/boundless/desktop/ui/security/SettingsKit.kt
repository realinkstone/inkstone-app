package moe.boundless.desktop.ui.security

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.TextRole
import moe.boundless.desktop.ui.AppSpinner
import moe.boundless.desktop.ui.Eyebrow
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.ColumnScrollbar
import moe.boundless.desktop.ui.settings.scrollEdgeFade
import moe.boundless.kmp.ui.panel.SettingsGroup
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.panel

/**
 * The body of a settings page: a scrolling column of sections at a readable width, with a thin scrollbar. Shows the spinner until
 * [loaded], so a page never flashes the defaults of a state that is still being read.
 */
@Composable
internal fun SettingsBody(
    loaded: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!loaded) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { AppSpinner() }
        return
    }
    val scroll = rememberScrollState()
    Box(modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .scrollEdgeFade(scroll)
                .verticalScroll(scroll)
                .padding(end = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(Dimens.sectionGap),
            content = content,
        )
        ColumnScrollbar(scroll, Modifier.align(Alignment.CenterEnd))
    }
}

/** A titled section: the small label, a group of rows and, under it, a quiet note. */
@Composable
internal fun SettingsSection(
    title: String?,
    modifier: Modifier = Modifier,
    note: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val panel = MaterialTheme.panel
    Column(modifier.widthIn(max = Dimens.readableMaxWidth).fillMaxWidth()) {
        if (title != null) Eyebrow(title)
        SettingsGroup(content = content)
        if (note != null) {
            Text(note, Modifier.padding(start = 4.dp, top = 6.dp), style = panel.typography.style(TextRole.Meta))
        }
    }
}

/** Shows the message of a state holder once as a notice, then says it was shown. */
@Composable
internal fun MessageNotice(
    id: Long?,
    text: String?,
    onShown: (Long) -> Unit,
) {
    val notices = LocalNotices.current
    LaunchedEffect(id) {
        if (id == null || text == null) return@LaunchedEffect
        notices(text)
        onShown(id)
    }
}
