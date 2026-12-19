package moe.boundless.kmp.settings.backup

import java.text.DateFormat
import java.util.Date

/** The words of the Backup page that depend on a date. */
internal object BackupLabels {
    fun date(epochMillis: Long): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMillis))
}
