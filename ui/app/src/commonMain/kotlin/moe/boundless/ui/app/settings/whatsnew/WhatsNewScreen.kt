package moe.boundless.ui.app.settings.whatsnew

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.whatsnew_failed
import moe.boundless.ui.app.resources.whatsnew_retry
import moe.boundless.ui.app.resources.whatsnew_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** What a line of a release's notes is. */
public enum class WhatsNewKind { New, Improved, Removed }

/** One line of a release's notes. */
public class WhatsNewItem(
    public val kind: WhatsNewKind,
    public val text: String,
)

/** One published version: its heading and the lines of its notes. */
public class WhatsNewEntry(
    public val title: String,
    public val items: List<WhatsNewItem>,
)

/** Test tags of the What's New page. */
public object WhatsNewTags {
    public const val SCREEN: String = "whatsnew_screen"
    public const val RETRY: String = "whatsnew_retry"
}

private val NewInk = Color(0xFF22C55E)
private val ImprovedInk = Color(0xFFEAB308)

/**
 * What's New in Mint: the notes of the latest versions, each line marked as the Discord posts mark it (a green plus for new, a yellow
 * slash for improved, a red x for removed). The platform loads [entries] and says when it [failed].
 */
@Composable
public fun WhatsNewScreen(
    entries: List<WhatsNewEntry>,
    failed: Boolean,
    onRetry: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.whatsnew_title),
        onBack,
        modifier.testTag(WhatsNewTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
                if (failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        MintBody(stringResource(Res.string.whatsnew_failed), color = MintColors.Dim)
                        MintTextAction(
                            stringResource(Res.string.whatsnew_retry),
                            onRetry,
                            Modifier.testTag(WhatsNewTags.RETRY),
                            tone = MintTone.Accent,
                        )
                    }
                } else {
                    MintSpinner()
                }
            }
        }
        for (entry in entries) {
            MintSection(entry.title)
            for (item in entry.items) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val (mark, ink) =
                        when (item.kind) {
                            WhatsNewKind.New -> "+" to NewInk
                            WhatsNewKind.Improved -> "/" to ImprovedInk
                            WhatsNewKind.Removed -> "x" to MintColors.Error
                        }
                    MonoLabel(mark, Modifier.padding(top = 2.dp), ink)
                    MintBody(item.text, Modifier.weight(1f))
                }
            }
        }
    }
}
