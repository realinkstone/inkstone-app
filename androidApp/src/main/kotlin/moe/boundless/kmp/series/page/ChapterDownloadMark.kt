package moe.boundless.kmp.series.page

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterDownload
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.roundToInt

/** The glyph at the end of a chapter row that says what its download is doing. */
@Composable
internal fun ChapterDownloadMark(
    download: ChapterDownload,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val size = Modifier.size(ChapterRowRecipes.ICON_DP.dp)
    when (download.status) {
        DownloadStatus.Completed -> {
            Icon(
                imageVector = Icons.Outlined.DownloadDone,
                contentDescription = stringResource(R.string.series_download_completed),
                modifier = modifier.then(size),
                tint = theme.accentInk,
            )
        }

        DownloadStatus.Queued -> {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = stringResource(R.string.series_download_queued),
                modifier = modifier.then(size),
                tint = theme.textMuted,
            )
        }

        DownloadStatus.Paused -> {
            Icon(
                imageVector = Icons.Outlined.Pause,
                contentDescription = stringResource(R.string.series_download_paused),
                modifier = modifier.then(size),
                tint = theme.textMuted,
            )
        }

        DownloadStatus.Failed -> {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = stringResource(R.string.series_download_failed),
                modifier = modifier.then(size),
                tint = MaterialTheme.colorScheme.error,
            )
        }

        DownloadStatus.Downloading -> {
            val progress = download.progress
            val description =
                if (progress == null) {
                    stringResource(R.string.series_download_running)
                } else {
                    stringResource(R.string.series_download_running_percent, (progress * PERCENT).roundToInt().coerceIn(0, PERCENT))
                }
            val semantic = modifier.then(size).semantics { contentDescription = description }
            if (progress == null) {
                AppSpinner(modifier = semantic, strokeWidth = STROKE.dp, color = theme.accent.tint)
            } else {
                CircularProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = semantic,
                    strokeWidth = STROKE.dp,
                    color = theme.accent.tint,
                )
            }
        }
    }
}

private const val PERCENT = 100
private const val STROKE = 2
