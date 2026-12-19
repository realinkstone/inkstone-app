package moe.boundless.ui.app.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.community.Person
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.cg_cancel
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import org.jetbrains.compose.resources.stringResource

/** Where the guild pages lead. A page never touches the back stack itself; each host maps these onto its own stack. */
public class GuildNav(
    public val back: () -> Unit,
    public val openDiscover: () -> Unit = {},
    /** A guild page by slug; null is the reader's own guild. */
    public val openGuild: (slug: String?) -> Unit = {},
    public val openReader: (Person) -> Unit = {},
    public val openMembers: (slug: String) -> Unit = {},
    public val openRequests: (slug: String) -> Unit = {},
    public val openRanks: (slug: String) -> Unit = {},
    public val openSettings: (slug: String) -> Unit = {},
    public val openLook: (slug: String) -> Unit = {},
    /** Shares the guild's link; null leaves the action out. */
    public val shareGuild: ((slug: String) -> Unit)? = null,
)

/** A notice that rises and goes: [text] is shown when it turns non-null, and [onShown] clears it in its holder. */
@Composable
internal fun GuildToast(
    text: String?,
    onShown: () -> Unit,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    var counter by remember { mutableLongStateOf(0L) }
    var key by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(text) {
        if (text != null) {
            counter += 1
            key = counter
        } else {
            key = null
        }
    }
    MintToast(key, text, onShown, modifier, isError)
}

/** A spinner in a block of its own height, for a list that is still loading. */
@Composable
internal fun GuildLoading() {
    Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { MintSpinner(size = 28.dp) }
}

/** A list row: a mark at the start, a title and a line under it, and what goes at the end. */
@Composable
internal fun GuildListRow(
    title: AnnotatedString,
    subtitle: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val fonts = LocalMintFonts.current
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(title, style = MintType.title(fonts).copy(color = MintColors.Bone), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) BasicText(subtitle, style = mintNote(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke(this)
    }
}

/** A yes or no question: the confirm action in the error tone when [danger]. */
@Composable
internal fun GuildConfirm(
    title: String,
    body: String,
    confirm: String,
    danger: Boolean,
    animate: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MintDialog(title, onDismiss, message = body, animate = animate) {
        MintTextAction(stringResource(Res.string.cg_cancel), onDismiss)
        MintTextAction(
            confirm,
            {
                onDismiss()
                onConfirm()
            },
            tone = if (danger) MintTone.Error else MintTone.Accent,
        )
    }
}

/** The solid action of a page, dimmed and inert while [enabled] is false. */
@Composable
internal fun GuildButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(modifier.alpha(if (enabled) 1f else 0.4f)) {
        moe.boundless.ui.mint
            .MintButton(text, { if (enabled) onClick() }, Modifier.fillMaxWidth())
    }
}
