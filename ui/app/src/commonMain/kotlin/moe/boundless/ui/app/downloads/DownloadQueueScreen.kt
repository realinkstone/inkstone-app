package moe.boundless.ui.app.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.downloads.DownloadGate
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.downloads.screen.DownloadQueueEvent
import moe.boundless.feature.downloads.screen.DownloadQueueUiState
import moe.boundless.feature.downloads.screen.QueueRow
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.community.mintNote
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.dlq_allow_cellular
import moe.boundless.ui.app.resources.dlq_cancel
import moe.boundless.ui.app.resources.dlq_clear_failed
import moe.boundless.ui.app.resources.dlq_count
import moe.boundless.ui.app.resources.dlq_down
import moe.boundless.ui.app.resources.dlq_empty
import moe.boundless.ui.app.resources.dlq_empty_body
import moe.boundless.ui.app.resources.dlq_gave_up
import moe.boundless.ui.app.resources.dlq_held_cellular_ask
import moe.boundless.ui.app.resources.dlq_held_cellular_never
import moe.boundless.ui.app.resources.dlq_held_wifi
import moe.boundless.ui.app.resources.dlq_loading
import moe.boundless.ui.app.resources.dlq_pages
import moe.boundless.ui.app.resources.dlq_pause
import moe.boundless.ui.app.resources.dlq_paused_banner
import moe.boundless.ui.app.resources.dlq_resume
import moe.boundless.ui.app.resources.dlq_retry
import moe.boundless.ui.app.resources.dlq_retry_due
import moe.boundless.ui.app.resources.dlq_retry_failed
import moe.boundless.ui.app.resources.dlq_retry_in
import moe.boundless.ui.app.resources.dlq_status_downloading
import moe.boundless.ui.app.resources.dlq_status_failed
import moe.boundless.ui.app.resources.dlq_status_paused
import moe.boundless.ui.app.resources.dlq_status_queued
import moe.boundless.ui.app.resources.dlq_title
import moe.boundless.ui.app.resources.dlq_top
import moe.boundless.ui.app.resources.dlq_up
import moe.boundless.ui.app.resources.dlq_wait_cellular
import moe.boundless.ui.app.resources.dlq_wait_wifi
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock

/** Test tags of the Download Queue page. */
public object DownloadQueueTags {
    public const val PAGE: String = "queue_page"
    public const val LIST: String = "queue_list"
    public const val PAUSE: String = "queue_pause"
    public const val RETRY_FAILED: String = "queue_retry_failed"
    public const val CLEAR_FAILED: String = "queue_clear_failed"
    public const val ALLOW_CELLULAR: String = "queue_allow_cellular"
    public const val EMPTY: String = "queue_empty"

    public fun row(key: String): String = "queue_row_$key"

    public fun cancel(key: String): String = "queue_cancel_$key"

    public fun retry(key: String): String = "queue_retry_$key"

    public fun top(key: String): String = "queue_top_$key"

    public fun up(key: String): String = "queue_up_$key"

    public fun down(key: String): String = "queue_down_$key"
}

private val ColumnWidth = 680.dp
private const val RETRY_TICK_MS = 15_000L

/**
 * The Download Queue page in Mint: the chapters waiting, downloading and paused in processing order, then the failed ones. Pause All,
 * Retry Failed and Clear Failed lead the list; each row can be cancelled, retried, moved up, down or to the top, and a chapter that
 * waits for its automatic retry counts down.
 */
@Composable
public fun DownloadQueueScreen(
    state: DownloadQueueUiState,
    onEvent: (DownloadQueueEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    val direction = LocalLayoutDirection.current
    var now by remember { mutableLongStateOf(Clock.System.now().toEpochMilliseconds()) }
    LaunchedEffect(state.rows.size) {
        while (true) {
            delay(RETRY_TICK_MS)
            now = Clock.System.now().toEpochMilliseconds()
        }
    }
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(DownloadQueueTags.PAGE), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = ColumnWidth)
                .fillMaxSize()
                .padding(
                    start = contentPadding.calculateStartPadding(direction),
                    end = contentPadding.calculateEndPadding(direction),
                    top = contentPadding.calculateTopPadding(),
                ),
        ) {
            MintTopBar("", onBack = onBack, backLabel = stringResource(Res.string.back))
            if (!state.isLoaded) {
                Headline(animate)
                MonoLabel(stringResource(Res.string.dlq_loading), Modifier.padding(horizontal = MintMetrics.Gutter, vertical = 16.dp))
            } else {
                val keys = state.reorderable.map { it.key }
                LazyColumn(
                    Modifier.fillMaxWidth().testTag(DownloadQueueTags.LIST),
                    contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
                ) {
                    item(key = "head") { Head(state, onEvent, animate) }
                    items(state.rows, key = { it.key }) { row -> Item(row, keys, now, onEvent) }
                }
            }
        }
        val message = state.message
        MintToast(
            message?.id,
            message?.text,
            { message?.let { onEvent(DownloadQueueEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = message?.isError == true,
        )
    }
}

@Composable
private fun Headline(animate: Boolean) {
    FittedHeadline(
        stringResource(Res.string.dlq_title),
        Modifier.padding(horizontal = MintMetrics.Gutter).padding(top = 4.dp, bottom = 8.dp),
        largest = 56.sp,
        animate = animate,
    )
}

@Composable
private fun Head(
    state: DownloadQueueUiState,
    onEvent: (DownloadQueueEvent) -> Unit,
    animate: Boolean,
) {
    val fonts = LocalMintFonts.current
    Column {
        Headline(animate)
        if (state.rows.isEmpty()) {
            Column(Modifier.padding(horizontal = MintMetrics.Gutter, vertical = 16.dp).testTag(DownloadQueueTags.EMPTY)) {
                BasicText(stringResource(Res.string.dlq_empty), style = MintType.title(fonts))
                BasicText(stringResource(Res.string.dlq_empty_body), Modifier.padding(top = 4.dp), style = noteStyle())
            }
            return@Column
        }
        Row(Modifier.padding(horizontal = MintMetrics.Gutter).padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
            MintNumeral(state.rows.size.toString(), size = 56.sp)
            BasicText(
                pluralStringResource(Res.plurals.dlq_count, state.rows.size),
                Modifier.padding(start = 10.dp, bottom = 10.dp),
                style = MintType.body(fonts).copy(color = MintColors.Dim),
            )
        }
        FlowRow(
            Modifier.padding(horizontal = MintMetrics.Gutter - 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MintTextAction(
                stringResource(if (state.isPaused) Res.string.dlq_resume else Res.string.dlq_pause),
                { onEvent(if (state.isPaused) DownloadQueueEvent.ResumeAll else DownloadQueueEvent.PauseAll) },
                Modifier.testTag(DownloadQueueTags.PAUSE),
                tone = if (state.isPaused) MintTone.Accent else MintTone.Bone,
            )
            if (state.failedCount > 0) {
                MintTextAction(
                    stringResource(Res.string.dlq_retry_failed),
                    { onEvent(DownloadQueueEvent.RetryAllFailed) },
                    Modifier.testTag(DownloadQueueTags.RETRY_FAILED),
                    tone = MintTone.Accent,
                )
                MintTextAction(
                    stringResource(Res.string.dlq_clear_failed),
                    { onEvent(DownloadQueueEvent.ClearFailed) },
                    Modifier.testTag(DownloadQueueTags.CLEAR_FAILED),
                    tone = MintTone.Dim,
                )
            }
        }
        val note = noteOf(state)
        if (note != null) BasicText(note, Modifier.padding(horizontal = MintMetrics.Gutter).padding(top = 4.dp), style = noteStyle())
        if (state.held == DownloadGate.AskCellular) {
            MintTextAction(
                stringResource(Res.string.dlq_allow_cellular),
                { onEvent(DownloadQueueEvent.AllowCellular) },
                Modifier.padding(horizontal = MintMetrics.Gutter - 6.dp).testTag(DownloadQueueTags.ALLOW_CELLULAR),
                tone = MintTone.Accent,
            )
        }
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter).padding(top = 8.dp))
    }
}

@Composable
private fun noteStyle() = mintNote(LocalMintFonts.current)

@Composable
private fun noteOf(state: DownloadQueueUiState): String? {
    state.pauseNotice?.let { return it }
    return when (state.held) {
        DownloadGate.AskCellular -> stringResource(Res.string.dlq_held_cellular_ask)
        DownloadGate.BlockedCellular -> stringResource(Res.string.dlq_held_cellular_never)
        DownloadGate.BlockedWifiOnly -> stringResource(Res.string.dlq_held_wifi)
        DownloadGate.Allow -> if (state.isPaused) stringResource(Res.string.dlq_paused_banner) else null
    }
}

@Composable
private fun detailText(detail: QueueDetail): String? =
    when (detail) {
        QueueDetail.None -> null
        is QueueDetail.RetryIn -> stringResource(Res.string.dlq_retry_in, detail.inText, detail.attempt, detail.limit)
        is QueueDetail.RetryDue -> stringResource(Res.string.dlq_retry_due, detail.attempt, detail.limit)
        is QueueDetail.GaveUp -> pluralStringResource(Res.plurals.dlq_gave_up, detail.attempts, detail.attempts)
        is QueueDetail.Error -> detail.text
        QueueDetail.WaitWifi -> stringResource(Res.string.dlq_wait_wifi)
        QueueDetail.WaitCellular -> stringResource(Res.string.dlq_wait_cellular)
        is QueueDetail.Pages -> stringResource(Res.string.dlq_pages, detail.done, detail.total)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Item(
    row: QueueRow,
    keys: List<String>,
    now: Long,
    onEvent: (DownloadQueueEvent) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val failed = row.status == DownloadStatus.Failed
    val word = DownloadsRules.statusOf(row)
    val status =
        stringResource(
            when (word) {
                QueueStatusWord.Downloading -> Res.string.dlq_status_downloading
                QueueStatusWord.Paused -> Res.string.dlq_status_paused
                QueueStatusWord.Failed -> Res.string.dlq_status_failed
                QueueStatusWord.Waiting -> Res.string.dlq_status_queued
            },
        )
    val detail = detailText(DownloadsRules.detailOf(row, now))
    val index = keys.indexOf(row.key)
    Column(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).testTag(DownloadQueueTags.row(row.key))) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { onEvent(DownloadQueueEvent.OpenSeries(row.chapter.series)) }
                .padding(top = 14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(width = 40.dp, height = 56.dp).clip(RoundedCornerShape(2.dp))) {
                cover(
                    row.coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(it, row.chapter.series.sourceId) },
                    false,
                    Modifier.fillMaxSize(),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(row.title, style = MintType.title(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
                BasicText(row.chapterLabel, style = noteStyle(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                MonoLabel(status, color = if (failed) MintColors.ErrorInk else MintColors.Dim)
                if (detail != null) BasicText(detail, style = noteStyle(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        val progress = row.progress
        if (row.status == DownloadStatus.Downloading && progress != null) {
            MintProgressBar(progress, Modifier.padding(top = 10.dp))
        }
        FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (failed) {
                MintTextAction(
                    stringResource(Res.string.dlq_retry),
                    { onEvent(DownloadQueueEvent.Retry(row.key)) },
                    Modifier.testTag(DownloadQueueTags.retry(row.key)),
                    tone = MintTone.Accent,
                )
            } else {
                MintTextAction(
                    stringResource(Res.string.dlq_top),
                    { onEvent(DownloadQueueEvent.MoveToTop(row.key)) },
                    Modifier.testTag(DownloadQueueTags.top(row.key)),
                    tone = MintTone.Dim,
                    enabled = index > 0,
                )
                MintTextAction(
                    stringResource(Res.string.dlq_up),
                    { DownloadsRules.movedBy(keys, row.key, -1)?.let { onEvent(DownloadQueueEvent.Reorder(it)) } },
                    Modifier.testTag(DownloadQueueTags.up(row.key)),
                    tone = MintTone.Dim,
                    enabled = index > 0,
                )
                MintTextAction(
                    stringResource(Res.string.dlq_down),
                    { DownloadsRules.movedBy(keys, row.key, 1)?.let { onEvent(DownloadQueueEvent.Reorder(it)) } },
                    Modifier.testTag(DownloadQueueTags.down(row.key)),
                    tone = MintTone.Dim,
                    enabled = index in 0 until keys.size - 1,
                )
            }
            MintTextAction(
                stringResource(Res.string.dlq_cancel),
                { onEvent(DownloadQueueEvent.Cancel(row.key)) },
                Modifier.testTag(DownloadQueueTags.cancel(row.key)),
                tone = MintTone.Error,
            )
        }
        Hairline()
    }
}
