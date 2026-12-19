package moe.boundless.kmp.settings.errorlog

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.boundless.feature.settings.errorlog.ErrorLogViewModel
import moe.boundless.feature.settings.errorlog.ReportPurpose
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.MintPage
import moe.boundless.ui.app.settings.errorlog.ErrorLogScreen
import org.koin.compose.viewmodel.koinViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The Error Log page over the shared Mint [ErrorLogScreen]: Share and Copy hand the report to the system. */
@Composable
fun ErrorLogRoute(onBack: () -> Unit) {
    val viewModel = koinViewModel<ErrorLogViewModel>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    MintPage { padding, animate ->
        ErrorLogScreen(
            state,
            viewModel::onEvent,
            onBack,
            deliver = { purpose, text -> hand(context, purpose, text) },
            stamp = ::stamp,
            contentPadding = padding,
            animate = animate,
        )
    }
}

private val TimeOfDay: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DayAndTime: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d · HH:mm:ss")

/** The time of day, with the date in front when it is not from today. */
private fun stamp(epochMillis: Long): String {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(epochMillis).atZone(zone)
    return (if (at.toLocalDate() == LocalDate.now(zone)) TimeOfDay else DayAndTime).format(at)
}

// Shares the report as a text file under the cache, so a report of any size reaches the share sheet; or puts it on the clipboard.
private fun hand(
    context: Context,
    purpose: ReportPurpose,
    text: String,
): Boolean =
    runCatching {
        when (purpose) {
            ReportPurpose.Clipboard -> {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.errorlog_share_subject), text))
                true
            }

            ReportPurpose.Share -> {
                share(context, text)
            }
        }
    }.getOrDefault(false)

private fun share(
    context: Context,
    text: String,
): Boolean {
    val directory = File(context.cacheDir, "error-log-share").apply { mkdirs() }
    directory.listFiles()?.forEach { it.delete() }
    val name = "boundless-log-${java.time.LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))}.txt"
    val file = File(directory, name).apply { writeText(text) }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.reader.share", file, name)
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.errorlog_share_subject))
            clipData = ClipData.newRawUri(name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    val chooser =
        Intent.createChooser(send, context.getString(R.string.errorlog_share_title)).apply {
            clipData = send.clipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    context.startActivity(chooser)
    return true
}
