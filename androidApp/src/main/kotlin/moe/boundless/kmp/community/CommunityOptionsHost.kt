package moe.boundless.kmp.community

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import moe.boundless.kmp.settings.tracking.openInBrowserApp
import moe.boundless.ui.app.community.CommunityOptions
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** What the shared Community screens ask of Android: relative times, month names, the clipboard, the share sheet and the browser. */
@Composable
internal fun rememberCommunityOptions(): CommunityOptions {
    val context = LocalContext.current
    return remember(context) {
        CommunityOptions(
            ago = { millis ->
                DateUtils
                    .getRelativeTimeSpanString(
                        millis,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS,
                        DateUtils.FORMAT_ABBREV_RELATIVE,
                    ).toString()
            },
            monthName = { season -> seasonMonthName(season) },
            onCopy = { text ->
                (
                    context.getSystemService(
                        Context.CLIPBOARD_SERVICE,
                    ) as? ClipboardManager
                )?.setPrimaryClip(ClipData.newPlainText("text", text))
            },
            onShareText = { text ->
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(send, null))
            },
            language = Locale.getDefault().language,
            onOpenUrl = { openInBrowserApp(context, it) },
        )
    }
}

/** "YYYY-MM" as the long name of the month in the reader's language, or the word itself when it does not parse. */
private fun seasonMonthName(season: String?): String? {
    if (season == null) return null
    val month = season.substringAfter('-', "").toIntOrNull()?.takeIf { it in 1..12 } ?: return season
    return Month.of(month).getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault())
}
