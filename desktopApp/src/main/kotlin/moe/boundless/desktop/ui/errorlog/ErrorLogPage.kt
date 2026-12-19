package moe.boundless.desktop.ui.errorlog

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import moe.boundless.desktop.platform.FilePicker
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.LocalFilePicker
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.desktop.ui.settings.SettingsMintPage
import moe.boundless.feature.settings.errorlog.ErrorLogEvent
import moe.boundless.feature.settings.errorlog.ErrorLogViewModel
import moe.boundless.feature.settings.errorlog.ReportPurpose
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import moe.boundless.ui.app.settings.errorlog.ErrorLogScreen as MintErrorLogScreen

private val TimeOfDay: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
private val DayAndTime: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d · HH:mm:ss")
private val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

/** The time of day, with the date in front when it is not from today. */
internal fun stamp(
    epochMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
): String {
    val at = Instant.ofEpochMilli(epochMillis).atZone(zone)
    return (if (at.toLocalDate() == today) TimeOfDay else DayAndTime).format(at)
}

/** The Error Log page: the shared Mint screen. Copy puts the report on the clipboard, Save writes it to a text file the reader names. */
@Composable
internal fun ErrorLogScreen() {
    val holder = rememberHolder<ErrorLogViewModel>()
    val state by holder.state.collectAsState()
    val send = remember(holder) { { event: ErrorLogEvent -> holder.onEvent(event) } }
    val clipboard = LocalClipboardWriter.current
    val picker = LocalFilePicker.current
    val notices = LocalNotices.current
    SettingsMintPage { padding, animate, onBack ->
        MintErrorLogScreen(
            state,
            send,
            onBack,
            deliver = { _, _ -> },
            deliverChecked = { purpose, text ->
                when (purpose) {
                    ReportPurpose.Clipboard -> {
                        clipboard.write(text)
                    }

                    ReportPurpose.Share -> {
                        val saved = saveReport(picker, text)
                        if (saved == true) notices(ErrorLogText.SAVED)
                        saved != false
                    }
                }
            },
            onCopyEntry = { message -> clipboard.write(message) },
            stamp = { stamp(it) },
            contentPadding = padding,
            animate = animate,
        )
    }
}

// True when the file was written, null when the reader closed the dialog, false when it could not be written.
private suspend fun saveReport(
    picker: FilePicker,
    text: String,
): Boolean? {
    val name = "boundless-log-${LocalDateTime.now().format(FILE_STAMP)}.txt"
    val target = picker.saveFile(ErrorLogText.SAVE_TITLE, name) ?: return null
    return runCatching { Files.writeString(target, text) }.isSuccess
}
