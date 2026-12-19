package moe.boundless.desktop.ui.reader.novel

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import moe.boundless.core.model.reader.novel.ProseAnchor
import moe.boundless.core.model.reader.novel.ProseDocument
import moe.boundless.desktop.ui.common.ListScrollbar
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderAutoScroll
import moe.boundless.feature.reader.ReaderCommand
import moe.boundless.feature.reader.ReaderCommandRequest
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.rules.ViewportReport

/** The title of the chapter comes before the paragraphs, so a paragraph is at its index plus this. */
private const val HEADER_ITEMS = 1
private const val LINES_PER_STEP = 3
private const val MIN_EXTENT_DP = 1.0

/**
 * The text as one list of paragraphs. The mouse wheel, the scrollbar and the keys move it; what the viewport shows goes to the holder as
 * `NovelViewport`, and each command the holder gives (a page key, the scrubber, a line step) is done once and answered.
 */
@Composable
internal fun NovelScrollBody(
    text: NovelText,
    look: NovelLook,
    decor: NovelDecor,
    selection: NovelSelection,
    command: ReaderCommandRequest?,
    autoScroll: ReaderAutoScroll,
    onEvent: (ReaderEvent) -> Unit,
    footer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState()
    val document = remember(text.paragraphs) { ProseDocument(text.paragraphs) }
    val density = LocalDensity.current
    val latestEvent by rememberUpdatedState(onEvent)
    var landed by remember(text.chapterId) { mutableStateOf(text.landing == null || text.landing?.chapterId != text.chapterId) }

    val landing = text.landing
    LaunchedEffect(landing?.id, text.chapterId) {
        if (landing == null) return@LaunchedEffect
        if (landing.chapterId == text.chapterId) land(list, document, landing.fraction ?: 0.0)
        landed = true
        latestEvent(ReaderEvent.LandingHandled(landing.id))
    }

    LaunchedEffect(command?.id) {
        val request = command ?: return@LaunchedEffect
        perform(list, document, request.command, text, density.density, look)
        latestEvent(ReaderEvent.CommandHandled(request.id))
    }

    LaunchedEffect(autoScroll.playing, autoScroll.pointsPerSecond) {
        if (!autoScroll.playing || autoScroll.pointsPerSecond <= 0.0) return@LaunchedEffect
        var last = 0L
        var carry = 0.0
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) carry += autoScroll.pointsPerSecond * density.density * (now - last) / NANOS_PER_SECOND
                last = now
            }
            val whole = carry.toInt()
            if (whole != 0) {
                carry -= whole
                list.scrollBy(whole.toFloat())
            }
        }
    }

    LaunchedEffect(text.chapterId, landed, document) {
        if (!landed) return@LaunchedEffect
        val reporter = NovelReporter { latestEvent(it) }
        snapshotFlow { positionOf(list, document, density.density) }.collectLatest { next ->
            if (!reporter.offer(next, settled = false)) {
                delay(ViewportReport.OFFSET_ONLY_INTERVAL_MILLIS)
                reporter.offer(next, settled = true)
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = look.topDp.dp, bottom = look.bottomDp.dp),
        ) {
            item(key = "title", contentType = "title") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(
                        text.title,
                        style = look.titleStyle,
                        modifier =
                            Modifier
                                .widthIn(max = look.measureDp.dp)
                                .fillMaxWidth()
                                .padding(horizontal = look.sideDp.dp)
                                .padding(bottom = (look.paragraphSpacingDp * 2).dp),
                    )
                }
            }
            itemsIndexed(text.paragraphs, key = { index, _ -> "p$index" }, contentType = { _, _ -> "paragraph" }) { index, paragraph ->
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    ProseParagraph(
                        paragraph = index,
                        text = paragraph,
                        decorations = decor.of(index),
                        style = look.indentedStyle,
                        selection = selection,
                        onTap = { latestEvent(ReaderEvent.ToggleChrome) },
                        modifier =
                            Modifier
                                .widthIn(max = look.measureDp.dp)
                                .fillMaxWidth()
                                .padding(horizontal = look.sideDp.dp)
                                .padding(bottom = look.paragraphSpacingDp.dp),
                    )
                }
            }
            item(key = "end", contentType = "end") {
                Box(Modifier.fillMaxWidth().padding(top = 24.dp), contentAlignment = Alignment.TopCenter) { footer() }
            }
        }
        ListScrollbar(list, Modifier.align(Alignment.CenterEnd))
    }
    // The match the reader is on comes into view when it changes.
    LaunchedEffect(text.currentMatch, text.matches) {
        val hit = text.matches.getOrNull(text.currentMatch) ?: return@LaunchedEffect
        list.animateScrollToItem(hit.paragraph + HEADER_ITEMS)
    }
}

private const val NANOS_PER_SECOND = 1_000_000_000.0

// The place the viewport is at: the first paragraph in view and how far into it, the share of the chapter, and how far it can scroll.
private fun positionOf(
    list: LazyListState,
    document: ProseDocument,
    density: Float,
): ReaderEvent.NovelViewport {
    val info = list.layoutInfo
    val paragraphs = document.paragraphs
    val index = list.firstVisibleItemIndex
    val paragraph = (index - HEADER_ITEMS).coerceIn(0, (paragraphs.size - 1).coerceAtLeast(0))
    val sizes = info.visibleItemsInfo
    val first = sizes.firstOrNull()?.size ?: 0
    val within = if (index >= HEADER_ITEMS && first > 0) list.firstVisibleItemScrollOffset.toDouble() / first else 0.0
    val offset = (within * (paragraphs.getOrNull(paragraph)?.length ?: 0)).toInt()
    val atEnd = !list.canScrollForward
    val average = if (sizes.isEmpty()) 0.0 else sizes.sumOf { it.size }.toDouble() / sizes.size
    val viewport = (info.viewportEndOffset - info.viewportStartOffset).toDouble()
    val total = average * info.totalItemsCount
    val extentPx = (total - viewport).coerceAtLeast(0.0)
    val extent = if (atEnd && index == 0 && list.firstVisibleItemScrollOffset == 0) 0.0 else extentPx / density
    val scrolled = if (atEnd) extent else (index * average + list.firstVisibleItemScrollOffset) / density
    val fraction = if (atEnd) 1.0 else document.fractionOf(ProseAnchor(paragraph, offset))
    return ReaderEvent.NovelViewport(
        paragraph = paragraph,
        offset = offset,
        fraction = fraction,
        page = -1,
        pageCount = 0,
        extent = if (extent < MIN_EXTENT_DP) 0.0 else extent,
        scrollOffset = scrolled,
    )
}

private suspend fun land(
    list: LazyListState,
    document: ProseDocument,
    fraction: Double,
) {
    if (fraction <= 0.0) {
        list.scrollToItem(0)
        return
    }
    val anchor = document.anchorAt(fraction)
    list.scrollToItem(anchor.paragraph + HEADER_ITEMS)
    val length = document.paragraphs.getOrNull(anchor.paragraph)?.length ?: 0
    val size =
        list.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == anchor.paragraph + HEADER_ITEMS }
            ?.size ?: 0
    if (length > 0 && size > 0) list.scrollBy(size * (anchor.offset.toFloat() / length))
}

private suspend fun perform(
    list: LazyListState,
    document: ProseDocument,
    command: ReaderCommand,
    text: NovelText,
    density: Float,
    look: NovelLook,
) {
    val viewport = (list.layoutInfo.viewportEndOffset - list.layoutInfo.viewportStartOffset).toFloat()
    when (command) {
        is ReaderCommand.ScrollViewport -> {
            list.animateScrollBy((if (command.forward) 1f else -1f) * viewport * command.fraction.toFloat())
        }

        is ReaderCommand.ScrollLine -> {
            list.animateScrollBy((if (command.forward) 1f else -1f) * look.sizeSp * density * LINE_PX_RATIO * LINES_PER_STEP)
        }

        is ReaderCommand.ScrollToFraction -> {
            if (command.chapterId == text.chapterId) land(list, document, command.fraction)
        }

        else -> {}
    }
}

private const val LINE_PX_RATIO = 1.55f
