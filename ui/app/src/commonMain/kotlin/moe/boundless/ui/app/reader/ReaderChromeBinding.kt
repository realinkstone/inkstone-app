package moe.boundless.ui.app.reader

import moe.boundless.core.model.reader.BottomBarCenterSlot
import moe.boundless.core.model.reader.ComicReadingMode
import moe.boundless.core.model.reader.PagedProgress
import moe.boundless.core.model.reader.ReaderLabels
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderPhase
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.comic.input.AutoPlayKind
import moe.boundless.feature.reader.comic.input.AutoPlayMenu
import moe.boundless.feature.reader.comic.input.AutoPlayMenus
import moe.boundless.feature.reader.comic.input.AutoPlayPreset
import moe.boundless.feature.reader.novel.viewport.NovelLabels
import moe.boundless.feature.reader.rules.ReaderKind
import kotlin.math.max

/** The Mint controls of a reader, read from its state, and what each control sends back. Android, the desktop and iOS share it. */
public object ReaderChromeBinding {
    /**
     * The controls for [state], or null until the reader is open on a chapter. [statusLine] is off where a host draws its own bar;
     * [extraTools] go at the end of the tool row (the desktop's full screen).
     */
    public fun model(
        state: ReaderUiState,
        statusLine: Boolean = false,
        extraTools: List<ReaderTool> = emptyList(),
    ): ReaderChromeModel? {
        val title = state.title ?: return null
        val chapter = state.chapter ?: return null
        if (state.phase != ReaderPhase.Ready) return null
        val kind = state.kind ?: return null
        val progress = state.progress
        val novel = kind == ReaderKind.Novel
        val steps = !state.flowsAcrossChapters
        if (novel) {
            val settings = state.novelSettings
            val hasText = (state.body as? ReaderBody.Novel)?.text?.paragraphs?.any { it.isNotBlank() } == true
            val paged = settings.readingMode.isPaged && hasText
            val pages = max(progress.pageCount, 1)
            val page = progress.page.coerceIn(0, pages - 1)
            return ReaderChromeModel(
                title = title.title,
                chapter = chapter.label,
                page = page + 1,
                pages = pages,
                novel = true,
                hasPrevious = chapter.hasPrevious,
                hasNext = chapter.hasNext,
                autoScrolling = state.autoScroll.playing,
                incognito = title.incognito,
                progress = (if (paged) PagedProgress.fractionOf(page, pages) else progress.fraction).toFloat(),
                percent = !paged,
                tools = novelTools(state, hasText) + extraTools,
                chapterSteps = steps,
                reverse = paged && settings.readingMode.isRtl,
                showBookmark = false,
                statusLine = statusLine,
                valueText = NovelLabels.position(progress, paged),
                translating =
                    state.translation.novel.progress
                        .takeIf { it.running }
                        ?.fraction
                        ?.toFloat(),
            )
        }
        val settings = state.comicSettings
        val pageCount = comicPageCount(state)
        val strip = settings.readingMode.isLongStrip || pageCount == 0
        val cells = if (progress.cellCount > 0) progress.cellCount else pageCount
        val page = if (progress.page >= 0) progress.page else PagedProgress.cellOf(progress.fraction, max(cells, 1))
        val auto =
            if (strip) {
                settings.readingMode.isLongStrip && settings.bottomBarCenterSlot == BottomBarCenterSlot.AutoScrollButton
            } else {
                settings.autoPageTurnSeconds > 0
            }
        return ReaderChromeModel(
            title = title.title,
            chapter = chapter.label,
            page = (page + progress.pageSpan).coerceAtMost(max(pageCount, 1)),
            pages = max(pageCount, 1),
            novel = false,
            hasPrevious = chapter.hasPrevious,
            hasNext = chapter.hasNext,
            autoScrolling = state.autoScroll.playing,
            incognito = title.incognito,
            progress = progress.fraction.toFloat(),
            percent = strip,
            tools = comicTools(state, auto) + extraTools,
            chapterSteps = steps,
            reverse = !strip && settings.readingMode == ComicReadingMode.PagedRtl,
            showBookmark = false,
            statusLine = statusLine,
            opensJump = !strip && pageCount > 1,
            speed = AutoPlayMenus.of(state)?.let(::speed),
            translating =
                state.translation.progress
                    .takeIf { it.running }
                    ?.fraction
                    ?.toFloat(),
            valueText =
                if (strip) {
                    ReaderLabels.strip(progress.fraction)
                } else {
                    ReaderLabels.paged((page until page + progress.pageSpan).toList(), pageCount) ?: ReaderLabels.strip(progress.fraction)
                },
        )
    }

    /** Whether the controls show: the holder's flag, except while Find takes the top edge. */
    public fun visible(state: ReaderUiState): Boolean = state.chrome.visible && state.sheet !is ReaderSheet.Find

    /** The event a tap on [action] sends, or null for one the host handles itself ([ReaderChromeAction.Back] closes the screen). */
    public fun event(
        action: ReaderChromeAction,
        state: ReaderUiState,
    ): ReaderEvent? =
        when (action) {
            ReaderChromeAction.Back -> {
                ReaderEvent.Close
            }

            ReaderChromeAction.Bookmark -> {
                ReaderEvent.ToggleBookmark
            }

            ReaderChromeAction.More, ReaderChromeAction.Settings -> {
                ReaderEvent.OpenQuickSettings
            }

            ReaderChromeAction.Previous -> {
                ReaderEvent.PreviousChapter
            }

            ReaderChromeAction.Next -> {
                ReaderEvent.NextChapter
            }

            ReaderChromeAction.AutoScroll -> {
                ReaderEvent.ToggleAutoScroll
            }

            ReaderChromeAction.Mode -> {
                ReaderEvent.CycleReadingMode
            }

            ReaderChromeAction.Direction -> {
                ReaderEvent.ToggleReadingDirection
            }

            ReaderChromeAction.Chapters -> {
                ReaderEvent.OpenChapterSheet
            }

            ReaderChromeAction.Comments -> {
                ReaderEvent.OpenComments
            }

            ReaderChromeAction.FontSmaller -> {
                ReaderEvent.StepFontSize(increase = false)
            }

            ReaderChromeAction.FontLarger -> {
                ReaderEvent.StepFontSize(increase = true)
            }

            ReaderChromeAction.Find -> {
                ReaderEvent.OpenFind
            }

            ReaderChromeAction.Layout -> {
                ReaderEvent.ToggleNovelLayout
            }

            ReaderChromeAction.ReadAloud -> {
                ReaderEvent.ToggleReadAloud
            }

            ReaderChromeAction.Marks -> {
                ReaderEvent.OpenMarks
            }

            ReaderChromeAction.Jump -> {
                ReaderEvent.OpenJumpToPage
            }

            ReaderChromeAction.Fullscreen -> {
                null
            }

            ReaderChromeAction.Translate -> {
                if (state.kind == ReaderKind.Novel) {
                    if (state.translation.novel.on) ReaderEvent.OpenNovelTranslation else ReaderEvent.SetNovelTranslation(true)
                } else {
                    ReaderEvent.SetChapterTranslation(!state.translation.chapterOn)
                }
            }
        }

    /** The event a hold on [action] sends: Translate opens its menu. Auto's hold menu is the host's own popup. */
    public fun holdEvent(
        action: ReaderChromeAction,
        state: ReaderUiState,
    ): ReaderEvent? =
        when {
            action != ReaderChromeAction.Translate -> null
            state.kind == ReaderKind.Novel -> ReaderEvent.OpenNovelTranslation
            else -> ReaderEvent.OpenTranslationMenu
        }

    /** Auto play's speed set to [value]. */
    public fun speed(value: Double): ReaderEvent = ReaderEvent.SetAutoPlaySpeed(value)

    // A strip speeds up with more points a second, a paged comic with fewer seconds a page.
    private fun speed(menu: AutoPlayMenu): ReaderSpeed {
        val strip = menu.kind == AutoPlayKind.Strip
        val current = if (menu.off) menu.speedOf(AutoPlayPreset.Medium) else menu.value
        val up = if (strip) menu.step else -menu.step
        return ReaderSpeed(
            presets = AutoPlayPreset.entries.map { it.name to menu.speedOf(it) },
            chosen = if (menu.off) null else menu.preset?.let(menu::speedOf),
            label =
                when {
                    menu.off -> "Off"
                    strip -> "${menu.value.toInt()} pt/s"
                    else -> "${menu.value.toInt()} s"
                },
            slower = menu.snapped(current - up),
            faster = menu.snapped(current + up),
        )
    }

    /** The scrubber moved to [fraction]. */
    public fun scrub(fraction: Float): ReaderEvent = ReaderEvent.ScrubTo(fraction.toDouble())

    private fun comicTools(
        state: ReaderUiState,
        auto: Boolean,
    ): List<ReaderTool> {
        val mode = state.comicSettings.readingMode
        return buildList {
            add(ReaderTool(ReaderChromeAction.Chapters, "Chapters"))
            if (auto) add(ReaderTool(ReaderChromeAction.AutoScroll, "Auto", state.autoScroll.playing))
            val word =
                when {
                    mode.isLongStrip -> "Strip"
                    mode == ComicReadingMode.PagedVertical -> "Vertical"
                    else -> "Paged"
                }
            add(ReaderTool(ReaderChromeAction.Mode, word))
            if (mode.isHorizontalPaged) {
                add(
                    ReaderTool(
                        ReaderChromeAction.Direction,
                        if (mode ==
                            ComicReadingMode.PagedRtl
                        ) {
                            "RTL"
                        } else {
                            "LTR"
                        },
                    ),
                )
            }
            if (state.translation.available) add(ReaderTool(ReaderChromeAction.Translate, "Translate", state.translation.chapterOn))
            add(ReaderTool(ReaderChromeAction.Comments, "Comments"))
        }
    }

    private fun novelTools(
        state: ReaderUiState,
        hasText: Boolean,
    ): List<ReaderTool> {
        val mode = state.novelSettings.readingMode
        return buildList {
            add(ReaderTool(ReaderChromeAction.Chapters, "Chapters"))
            add(ReaderTool(ReaderChromeAction.FontSmaller, "A\u2212"))
            add(ReaderTool(ReaderChromeAction.FontLarger, "A+"))
            if (hasText && !mode.isPaged) add(ReaderTool(ReaderChromeAction.AutoScroll, "Auto", state.autoScroll.playing))
            if (state.listen.available) add(ReaderTool(ReaderChromeAction.ReadAloud, "Listen", state.listen.active))
            if (state.translation.available) add(ReaderTool(ReaderChromeAction.Translate, "Translate", state.translation.novel.on))
            add(ReaderTool(ReaderChromeAction.Layout, if (mode.isPaged) "Pages" else "Scroll"))
            if (mode.isPaged) add(ReaderTool(ReaderChromeAction.Direction, if (mode.isRtl) "RTL" else "LTR"))
            add(ReaderTool(ReaderChromeAction.Find, "Find"))
            add(ReaderTool(ReaderChromeAction.Bookmark, "Mark"))
            add(ReaderTool(ReaderChromeAction.Marks, "Marks"))
            add(ReaderTool(ReaderChromeAction.Comments, "Comments"))
        }
    }

    private fun comicPageCount(state: ReaderUiState): Int {
        val book = (state.body as? ReaderBody.Comic)?.book ?: return 0
        val id = state.chapter?.id
        val chapter = book.chapters.firstOrNull { it.chapterId == id } ?: book.chapters.firstOrNull()
        return chapter?.pages?.size ?: 0
    }
}
