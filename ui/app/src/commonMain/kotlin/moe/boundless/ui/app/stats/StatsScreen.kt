package moe.boundless.ui.app.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryContentType
import moe.boundless.core.model.library.ReadingTime
import moe.boundless.core.model.library.StatisticsPeriod
import moe.boundless.feature.library.tabs.DayReading
import moe.boundless.feature.library.tabs.StatsEvent
import moe.boundless.feature.library.tabs.StatsUiState
import moe.boundless.feature.library.tabs.TopTitle
import moe.boundless.feature.library.tabs.YearHeat
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.PosterGround
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.back
import moe.boundless.ui.app.resources.days_unit
import moe.boundless.ui.app.resources.stats_average
import moe.boundless.ui.app.resources.stats_busiest
import moe.boundless.ui.app.resources.stats_chapters
import moe.boundless.ui.app.resources.stats_collect
import moe.boundless.ui.app.resources.stats_collect_note
import moe.boundless.ui.app.resources.stats_collect_off
import moe.boundless.ui.app.resources.stats_comics
import moe.boundless.ui.app.resources.stats_days_read
import moe.boundless.ui.app.resources.stats_down
import moe.boundless.ui.app.resources.stats_empty_body
import moe.boundless.ui.app.resources.stats_empty_title
import moe.boundless.ui.app.resources.stats_estimate
import moe.boundless.ui.app.resources.stats_estimate_note
import moe.boundless.ui.app.resources.stats_habits
import moe.boundless.ui.app.resources.stats_kind_all
import moe.boundless.ui.app.resources.stats_kind_comics
import moe.boundless.ui.app.resources.stats_kind_novels
import moe.boundless.ui.app.resources.stats_last_week
import moe.boundless.ui.app.resources.stats_leaderboards
import moe.boundless.ui.app.resources.stats_library
import moe.boundless.ui.app.resources.stats_longest
import moe.boundless.ui.app.resources.stats_most_active
import moe.boundless.ui.app.resources.stats_novels
import moe.boundless.ui.app.resources.stats_period_all
import moe.boundless.ui.app.resources.stats_period_month
import moe.boundless.ui.app.resources.stats_period_three_months
import moe.boundless.ui.app.resources.stats_period_week
import moe.boundless.ui.app.resources.stats_recap
import moe.boundless.ui.app.resources.stats_split
import moe.boundless.ui.app.resources.stats_streak
import moe.boundless.ui.app.resources.stats_this_week
import moe.boundless.ui.app.resources.stats_this_week_only
import moe.boundless.ui.app.resources.stats_time_of_day
import moe.boundless.ui.app.resources.stats_time_of_day_none
import moe.boundless.ui.app.resources.stats_time_read
import moe.boundless.ui.app.resources.stats_title
import moe.boundless.ui.app.resources.stats_top
import moe.boundless.ui.app.resources.stats_up
import moe.boundless.ui.app.resources.stats_week
import moe.boundless.ui.app.resources.stats_year
import moe.boundless.ui.app.resources.stats_year_days
import moe.boundless.ui.app.resources.weekday_1
import moe.boundless.ui.app.resources.weekday_2
import moe.boundless.ui.app.resources.weekday_3
import moe.boundless.ui.app.resources.weekday_4
import moe.boundless.ui.app.resources.weekday_5
import moe.boundless.ui.app.resources.weekday_6
import moe.boundless.ui.app.resources.weekday_7
import moe.boundless.ui.app.resources.weekday_short_1
import moe.boundless.ui.app.resources.weekday_short_2
import moe.boundless.ui.app.resources.weekday_short_3
import moe.boundless.ui.app.resources.weekday_short_4
import moe.boundless.ui.app.resources.weekday_short_5
import moe.boundless.ui.app.resources.weekday_short_6
import moe.boundless.ui.app.resources.weekday_short_7
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintStatusBand
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTopBar
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.mintCaps
import moe.boundless.ui.mint.rememberDrawIn
import moe.boundless.ui.mint.rememberEntrances
import moe.boundless.ui.mint.rememberPlays
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Turns a top title into the reference its cover is loaded from. A platform may give its own, since sources may sign cover requests. */
public val LocalCoverRef: ProvidableCompositionLocal<(TopTitle) -> ImageRef?> =
    staticCompositionLocalOf {
        { title ->
            title.coverUrl?.takeIf { it.isNotBlank() }?.let {
                ImageRef(
                    url = it,
                    sourceId = title.series.sourceId,
                    headers = title.coverHeaders,
                )
            }
        }
    }

/** Wraps each most read row, so a platform can add its own handling, such as the desktop's right click menu. Passes through by default. */
public val LocalTopTitleRow: ProvidableCompositionLocal<@Composable (TopTitle, @Composable () -> Unit) -> Unit> =
    staticCompositionLocalOf { { _, content -> content() } }

/** Test tags of the Stats screen, shared by every platform's tests. */
public object StatsTags {
    public const val LIST: String = "stats_list"
    public const val HERO: String = "stats_hero"
    public const val STRIP: String = "stats_strip"
    public const val MOST_READ: String = "stats_most_read"
}

/** The widest the page grows, in dp. */
private const val PAGE_MAX_DP = 720

/** The numbers of the Stats page. Pure, so a test pins them. */
internal object StatsRecipes {
    /** The height of the top of the page with the poster of the most watched title behind it, and without one. */
    const val HERO_DP = 360
    const val HERO_PLAIN_DP = 200

    /** From this width on the poster keeps to the end side of the top, and takes this share of the width. */
    const val WIDE_DP = 560
    const val WIDE_ART_FRACTION = 0.6f

    /** The largest size of the headline of the time. */
    const val HEADLINE_LARGEST_SP = 104

    /** The size of a count and the number of characters of it that fit in half the page at that size. */
    const val COUNT_SP = 56
    const val COUNT_CHARS = 3

    /** The size of a time set as a figure and the number of characters of it that fit in half the page at that size. */
    const val TIME_SP = 34
    const val TIME_CHARS = 6

    /** The smallest size a figure shrinks to. */
    const val FIGURE_FLOOR_SP = 22

    /** The height of the two bar charts. */
    const val WEEK_BARS_DP = 120
    const val HOUR_BARS_DP = 96

    /** The width of the cover of the most watched title; the others have a smaller one. */
    const val LEAD_COVER_DP = 112
    const val ROW_COVER_DP = 52

    /** The size at which [text] is set: [base] when it fits in [fits] characters, smaller in proportion when it is longer. */
    fun fittedSp(
        text: String,
        base: Int,
        fits: Int,
    ): Int = if (text.length <= fits) base else (base * fits / text.length).coerceAtLeast(FIGURE_FLOOR_SP)

    fun countSp(text: String): Int = fittedSp(text, COUNT_SP, COUNT_CHARS)

    fun timeSp(text: String): Int = fittedSp(text, TIME_SP, TIME_CHARS)

    /** The rank of the title at [index] in two digits. */
    fun rank(index: Int): String = (index + 1).toString().padStart(2, '0')
}

/** How the bars of a chart rise one after another when the page draws them in. Pure, so a test pins it. */
internal object BarRules {
    /** The share of the whole draw in that the rise of one bar takes. */
    const val SPAN = 0.5f

    /** How much of its height the bar at [index] of [count] has risen when the whole draw in is [progress] along, from 0 to 1. */
    fun grown(
        progress: Float,
        index: Int,
        count: Int,
    ): Float {
        if (count <= 1) return progress.coerceIn(0f, 1f)
        val start = (1f - SPAN) * index.coerceIn(0, count - 1) / (count - 1)
        return ((progress - start) / SPAN).coerceIn(0f, 1f)
    }
}

/** Draws a cover: each platform gives its own image loader. The default draws an empty dark tile. */
public val LocalCoverImage: ProvidableCompositionLocal<@Composable (ImageRef?, Modifier) -> Unit> =
    staticCompositionLocalOf { { _, modifier -> Box(modifier.background(Color(0xFF1A1A1C))) } }

/**
 * The Stats screen in the Mint look, the same on every platform: the poster of the title watched most behind the period's time as the
 * one fitted headline and the change on last week, the counts as large figures, then the charts and most watched with their covers,
 * and the two switches. Its parts rise in as they come on screen, unless [animate] is off.
 */
@Composable
public fun StatsScreen(
    state: StatsUiState,
    onEvent: (StatsEvent) -> Unit,
    onOpenLeaderboard: (() -> Unit)?,
    onOpenRecap: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
    listState: LazyListState = rememberLazyListState(),
) {
    Box(modifier.fillMaxSize().background(MintColors.Page), contentAlignment = Alignment.TopCenter) {
        when {
            !state.isLoaded -> Unit
            !state.hasHistory -> EmptyStats(contentPadding, onBack, onOpenLeaderboard)
            else -> StatsList(state, onEvent, onOpenLeaderboard, onOpenRecap, onBack, contentPadding, animate, listState)
        }
        MintStatusBand(contentPadding.calculateTopPadding())
    }
}

/** Nothing watched yet: the page's bar with its way back, then the words centred in what is left. */
@Composable
private fun EmptyStats(
    padding: PaddingValues,
    onBack: (() -> Unit)?,
    onOpenLeaderboard: (() -> Unit)?,
) {
    val fonts = LocalMintFonts.current
    Column(Modifier.widthIn(max = PAGE_MAX_DP.dp).fillMaxSize().padding(padding)) {
        StatsTopBar(onBack)
        Column(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            FittedHeadline(stringResource(Res.string.stats_empty_title), Modifier.fillMaxWidth())
            BasicText(stringResource(Res.string.stats_empty_body), style = MintType.body(fonts))
            if (onOpenLeaderboard != null) MintButton(stringResource(Res.string.stats_leaderboards), onOpenLeaderboard)
        }
    }
}

/** The page's bar: its name in mono and, when [onBack] is given, the way back. */
@Composable
private fun StatsTopBar(onBack: (() -> Unit)?) {
    MintTopBar(stringResource(Res.string.stats_title), onBack = onBack, backLabel = stringResource(Res.string.back))
}

@Composable
private fun StatsList(
    state: StatsUiState,
    onEvent: (StatsEvent) -> Unit,
    onOpenLeaderboard: (() -> Unit)?,
    onOpenRecap: () -> Unit,
    onBack: (() -> Unit)?,
    padding: PaddingValues,
    animate: Boolean,
    listState: LazyListState,
) {
    val entrances = rememberEntrances()
    val art = state.topTitles.firstOrNull()?.let(LocalCoverRef.current)
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val oneSided = minOf(maxWidth, PAGE_MAX_DP.dp) >= StatsRecipes.WIDE_DP.dp
        LazyColumn(
            Modifier.widthIn(max = PAGE_MAX_DP.dp).fillMaxWidth().testTag(StatsTags.LIST),
            state = listState,
            contentPadding = padding,
        ) {
            item("title") { StatsTopBar(onBack) }
            item("controls") { Gutter { Controls(state, onEvent) } }
            if (!state.collectEnabled) {
                item("collect-off") { Gutter { MonoLabel(stringResource(Res.string.stats_collect_off), Modifier.padding(top = 12.dp)) } }
            }
            item("hero") { Hero(state, art, oneSided, animate, entrances) }
            item("counts") { Gutter { Counts(state, Modifier.fadeUp(entrances, "counts", 1, animate)) } }
            if (state.recap.hasData) {
                item("recap") {
                    Gutter {
                        MintButton(
                            "${stringResource(Res.string.stats_recap)} ${state.recap.year}",
                            onOpenRecap,
                            Modifier.padding(top = 32.dp),
                        )
                    }
                }
            }
            item("week") {
                Section(stringResource(Res.string.stats_week), Modifier.fadeUp(entrances, "week", 0, animate)) {
                    WeekBars(state.lastDays, animate, entrances)
                    WeekFigures(state)
                }
            }
            if (!state.year.isEmpty) {
                item("year") {
                    Section(stringResource(Res.string.stats_year), Modifier.fadeUp(entrances, "year", 0, animate)) { YearGrid(state.year) }
                }
            }
            item("habits") {
                Section(stringResource(Res.string.stats_habits), Modifier.fadeUp(entrances, "habits", 0, animate)) { Habits(state) }
            }
            item("hours") {
                Section(stringResource(Res.string.stats_time_of_day), Modifier.fadeUp(entrances, "hours", 0, animate)) {
                    Hours(state, animate, entrances)
                }
            }
            if (state.comicsMs + state.novelsMs > 0L) {
                item("split") {
                    Section(stringResource(Res.string.stats_split), Modifier.fadeUp(entrances, "split", 0, animate)) { Split(state) }
                }
            }
            if (state.topTitles.isNotEmpty()) {
                item("top") {
                    Section(stringResource(Res.string.stats_top)) {
                        MostRead(state.topTitles, animate, entrances) { onEvent(StatsEvent.OpenTitle(it)) }
                    }
                }
            }
            if (onOpenLeaderboard != null) {
                item("leaderboard") {
                    Gutter { MintButton(stringResource(Res.string.stats_leaderboards), onOpenLeaderboard, Modifier.padding(top = 36.dp)) }
                }
            }
            item("switches") { Gutter { Switches(state, onEvent) } }
        }
    }
}

@Composable
private fun Gutter(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter)) { content() }
}

/** A section: a rule, its name in mono, then its content. */
@Composable
private fun Section(
    name: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(top = 44.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Hairline()
        MonoLabel(name)
        content()
    }
}

@Composable
private fun Controls(
    state: StatsUiState,
    onEvent: (StatsEvent) -> Unit,
) {
    val periods =
        mapOf(
            StatisticsPeriod.Week to stringResource(Res.string.stats_period_week),
            StatisticsPeriod.Month to stringResource(Res.string.stats_period_month),
            StatisticsPeriod.ThreeMonths to stringResource(Res.string.stats_period_three_months),
            StatisticsPeriod.AllTime to stringResource(Res.string.stats_period_all),
        )
    val kinds =
        mapOf(
            LibraryContentType.All to stringResource(Res.string.stats_kind_all),
            LibraryContentType.Comics to stringResource(Res.string.stats_kind_comics),
            LibraryContentType.Novels to stringResource(Res.string.stats_kind_novels),
        )
    Column(Modifier.padding(top = 8.dp)) {
        MonoTabs(StatisticsPeriod.entries, state.period, { periods.getValue(it) }, { onEvent(StatsEvent.SetPeriod(it)) })
        MonoTabs(LibraryContentType.entries, state.contentKind, { kinds.getValue(it) }, { onEvent(StatsEvent.SetContentKind(it)) })
    }
}

/**
 * The top of the page: the poster of the title watched most as its ground, kept to the end side on a wide window, and over its foot
 * the period's time fitted to the width and this week against last. Without a poster the words stand on the page.
 */
@Composable
private fun Hero(
    state: StatsUiState,
    art: ImageRef?,
    oneSided: Boolean,
    animate: Boolean,
    entrances: Entrances,
) {
    val time = ReadingTime.format(state.totalTimeReadMs)
    val height = if (art != null) StatsRecipes.HERO_DP else StatsRecipes.HERO_PLAIN_DP
    Box(Modifier.fillMaxWidth().height(height.dp).testTag(StatsTags.HERO)) {
        if (art != null) {
            PosterGround(
                ref = art,
                blurred = false,
                modifier = Modifier.fillMaxSize(),
                artFraction = if (oneSided) StatsRecipes.WIDE_ART_FRACTION else 1f,
            )
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = MintMetrics.Gutter),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MonoLabel(stringResource(Res.string.stats_time_read))
            FittedHeadline(
                time,
                Modifier.fillMaxWidth(),
                largest = StatsRecipes.HEADLINE_LARGEST_SP.sp,
                animate = rememberPlays(entrances, "hero:$time", animate),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentDot()
                MonoLabel(weekChange(state.thisWeekMs, state.lastWeekMs), color = MintColors.Body)
            }
        }
    }
}

@Composable
private fun weekChange(
    thisWeek: Long,
    lastWeek: Long,
): String {
    if (lastWeek <= 0L) return stringResource(Res.string.stats_this_week_only, ReadingTime.format(thisWeek))
    val change = WeekChange.percent(thisWeek, lastWeek)
    return if (thisWeek >= lastWeek) stringResource(Res.string.stats_up, "$change%") else stringResource(Res.string.stats_down, "$change%")
}

/** One count: its figure, the unit that stands after it when it has one, and the name under it. */
private class CountCell(
    val number: String,
    val label: String,
    val unit: String? = null,
)

/** The four counts as large figures in two rows of two, under one rule: the figure in the display face over its name in mono. */
@Composable
private fun Counts(
    state: StatsUiState,
    modifier: Modifier = Modifier,
) {
    val cells =
        listOf(
            CountCell(state.chaptersRead.toString(), stringResource(Res.string.stats_chapters)),
            CountCell(state.titlesInLibrary.toString(), stringResource(Res.string.stats_library)),
            CountCell(
                state.streakDays.toString(),
                stringResource(Res.string.stats_streak),
                pluralStringResource(Res.plurals.days_unit, state.streakDays),
            ),
            CountCell(
                state.longestStreakDays.toString(),
                stringResource(Res.string.stats_longest),
                pluralStringResource(Res.plurals.days_unit, state.longestStreakDays),
            ),
        )
    Column(modifier.fillMaxWidth().padding(top = 28.dp).testTag(StatsTags.STRIP), verticalArrangement = Arrangement.spacedBy(30.dp)) {
        Hairline()
        cells.chunked(2).forEach { pair ->
            // A row sets its figures at the size the longest of them fits, so they stand on one line.
            val size = pair.minOf { StatsRecipes.countSp(it.number) }.sp
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { CountView(it, size, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun CountView(
    cell: CountCell,
    size: TextUnit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MintNumeral(cell.number, Modifier.alignByBaseline(), size, if (cell.number == "0") MintColors.Dim else MintColors.Bone)
            if (cell.unit != null) MonoLabel(cell.unit, Modifier.alignByBaseline())
        }
        MonoLabel(cell.label, maxLines = 2)
    }
}

/** The fourteen days as thin bars that rise in one after another, today in the accent, a day with nothing read a short stub. */
@Composable
private fun WeekBars(
    days: List<DayReading>,
    animate: Boolean,
    entrances: Entrances,
) {
    val accent = LocalMintAccent.current
    val most = (days.maxOfOrNull { it.readMs } ?: 0L).coerceAtLeast(1L)
    val drawn = rememberDrawIn(entrances, "week-bars", animate = animate)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.fillMaxWidth().height(StatsRecipes.WEEK_BARS_DP.dp)) {
            if (days.isEmpty()) return@Canvas
            val slot = size.width / days.size
            val bar = slot * 0.46f
            val stub = 2.dp.toPx()
            days.forEachIndexed { index, day ->
                val full = if (day.readMs <= 0L) stub else maxOf(stub, size.height * day.readMs / most)
                val height = stub + (full - stub) * BarRules.grown(drawn.value, index, days.size)
                val color = if (day.isToday) accent else MintColors.Bone.copy(alpha = if (day.readMs > 0L) 0.85f else 0.25f)
                drawRect(color, Offset(index * slot + (slot - bar) / 2, size.height - height), Size(bar, height))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            days.forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    MonoLabel(weekdayShort(day.dayOfWeek), color = if (day.isToday) MintColors.Bone else MintColors.Dim)
                }
            }
        }
    }
}

/** The last year as a grid of small squares, brighter for more reading, today ringed in the accent. */
@Composable
private fun YearGrid(year: YearHeat) {
    val accent = LocalMintAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(YEAR_WEEKS / 7f)) {
            val cell = size.width / YEAR_WEEKS
            val gap = cell * 0.18f
            year.weeks.forEachIndexed { column, week ->
                week.forEachIndexed { row, day ->
                    if (day.isFuture) return@forEachIndexed
                    val alpha = if (day.level == 0) 0.08f else 0.25f + 0.75f * day.level / YEAR_LEVELS
                    val color = if (day.isToday) accent else MintColors.Bone.copy(alpha = alpha)
                    drawRect(color, Offset(column * cell, row * cell), Size(cell - gap, cell - gap))
                }
            }
        }
        MonoLabel(pluralStringResource(Res.plurals.stats_year_days, year.daysRead, year.daysRead))
    }
}

/** Comics against novels: one bar split at their share, comics in bone, novels dim, and each time under it. */
@Composable
private fun Split(state: StatsUiState) {
    val total = (state.comicsMs + state.novelsMs).coerceAtLeast(1L)
    val comics = state.comicsMs.toFloat() / total
    val comicsTime = ReadingTime.format(state.comicsMs)
    val novelsTime = ReadingTime.format(state.novelsMs)
    val figure = minOf(StatsRecipes.timeSp(comicsTime), StatsRecipes.timeSp(novelsTime)).sp
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRect(MintColors.Bone, size = Size(size.width * comics, size.height))
            drawRect(MintColors.Dim.copy(alpha = 0.45f), Offset(size.width * comics, 0f), Size(size.width * (1 - comics), size.height))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Figure(comicsTime, stringResource(Res.string.stats_comics), figure, MintColors.Bone, Modifier.weight(1f))
            Figure(novelsTime, stringResource(Res.string.stats_novels), figure, MintColors.Dim, Modifier.weight(1f))
        }
    }
}

/** This week large and last week beside it in the dim colour. */
@Composable
private fun WeekFigures(state: StatsUiState) {
    val thisWeek = ReadingTime.format(state.thisWeekMs)
    val lastWeek = ReadingTime.format(state.lastWeekMs)
    val size = minOf(StatsRecipes.timeSp(thisWeek), StatsRecipes.timeSp(lastWeek)).sp
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Figure(thisWeek, stringResource(Res.string.stats_this_week), size, MintColors.Bone, Modifier.weight(1f))
        Figure(lastWeek, stringResource(Res.string.stats_last_week), size, MintColors.Dim, Modifier.weight(1f))
    }
}

/** A figure in the display face in capitals over its name in mono. */
@Composable
private fun Figure(
    value: String,
    label: String,
    size: TextUnit,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MintNumeral(value.mintCaps(), size = size, color = color)
        MonoLabel(label)
    }
}

/** The busiest day of the week as a headline, and the time on a day of watching and the days watched under it. */
@Composable
private fun Habits(state: StatsUiState) {
    val average = ReadingTime.format(state.averageMsPerReadingDay)
    val days = state.daysRead.toString()
    val size = minOf(StatsRecipes.timeSp(average), StatsRecipes.timeSp(days)).sp
    Column(verticalArrangement = Arrangement.spacedBy(28.dp)) {
        state.busiestWeekday?.let { day ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FittedHeadline(weekday(day), Modifier.fillMaxWidth(), largest = 72.sp, animate = false)
                MonoLabel(stringResource(Res.string.stats_busiest))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Figure(average, stringResource(Res.string.stats_average), size, MintColors.Bone, Modifier.weight(1f))
            Figure(days, stringResource(Res.string.stats_days_read), size, MintColors.Bone, Modifier.weight(1f))
        }
    }
}

/** The busiest hour as a large time, then the day's hours as thin bars that rise in, the busiest in the accent. */
@Composable
private fun Hours(
    state: StatsUiState,
    animate: Boolean,
    entrances: Entrances,
) {
    val busiest = state.busiestHour
    val fonts = LocalMintFonts.current
    if (busiest == null) {
        BasicText(stringResource(Res.string.stats_time_of_day_none), style = MintType.body(fonts))
        return
    }
    val accent = LocalMintAccent.current
    val most = (state.timeOfDayMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val drawn = rememberDrawIn(entrances, "hour-bars", animate = animate)
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MintNumeral(hour(busiest), Modifier.alignByBaseline(), 64.sp)
            MonoLabel(stringResource(Res.string.stats_most_active), Modifier.alignByBaseline())
        }
        Canvas(Modifier.fillMaxWidth().height(StatsRecipes.HOUR_BARS_DP.dp)) {
            val slot = size.width / state.timeOfDayMs.size
            val stub = 2.dp.toPx()
            state.timeOfDayMs.forEachIndexed { index, ms ->
                val full = maxOf(stub, size.height * ms / most)
                val height = stub + (full - stub) * BarRules.grown(drawn.value, index, state.timeOfDayMs.size)
                val color = if (index == busiest) accent else MintColors.Bone.copy(alpha = if (ms > 0) 0.7f else 0.2f)
                drawRect(color, Offset(index * slot + slot * 0.2f, size.height - height), Size(slot * 0.6f, height))
            }
        }
        Row(Modifier.fillMaxWidth()) { listOf(0, 6, 12, 18).forEach { MonoLabel(hour(it), Modifier.weight(1f)) } }
    }
}

/**
 * Most watched: the title watched most large, with its cover, its rank in the accent and a bar as long as the page, then the others
 * as rows with a smaller cover, a rank in the dim colour and a thin bar as long as their share of the leader's time. The bars draw in
 * from the left one after another.
 */
@Composable
private fun MostRead(
    titles: List<TopTitle>,
    animate: Boolean,
    entrances: Entrances,
    onOpen: (SeriesRef) -> Unit,
) {
    val rowWrapper = LocalTopTitleRow.current
    val leader = (titles.maxOfOrNull { it.timeReadMs } ?: 1L).coerceAtLeast(1L)
    Column(Modifier.testTag(StatsTags.MOST_READ), verticalArrangement = Arrangement.spacedBy(26.dp)) {
        titles.forEachIndexed { index, title ->
            val time = ReadingTime.format(title.timeReadMs)
            val drawn = rememberDrawIn(entrances, "top-bar" to title.series, index, animate)
            rowWrapper(title) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fadeUp(entrances, "top-row" to title.series, index, animate)
                        .clickable { onOpen(title.series) }
                        .semantics { contentDescription = "${index + 1}. ${title.title}, $time" },
                ) {
                    if (index == 0) {
                        LeadRow(title, time, drawn)
                    } else {
                        CompactRow(index, title, time, title.timeReadMs.toFloat() / leader, drawn)
                    }
                }
            }
        }
    }
}

/** The title watched most: a large cover, its rank, its name and time, and a full bar in the accent. */
@Composable
private fun LeadRow(
    title: TopTitle,
    time: String,
    drawn: State<Float>,
) {
    val cover = LocalCover.current
    val accent = LocalMintAccent.current
    val fonts = LocalMintFonts.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        cover(
            LocalCoverRef.current(title),
            false,
            Modifier.width(StatsRecipes.LEAD_COVER_DP.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(4.dp)),
        )
        Column(
            Modifier.weight(1f).height((StatsRecipes.LEAD_COVER_DP * 3 / 2).dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            MintNumeral(StatsRecipes.rank(0), size = 44.sp, color = accent)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                BasicText(
                    title.title,
                    style = MintType.figure(fonts).copy(fontSize = 20.sp, lineHeight = 24.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                MonoLabel(time)
            }
            ShareBar(1f, drawn, accent, 3.dp)
        }
    }
}

/** A title further down: its rank, a smaller cover, its name and time, and a thin bar as long as its share of the leader's time. */
@Composable
private fun CompactRow(
    index: Int,
    title: TopTitle,
    time: String,
    share: Float,
    drawn: State<Float>,
) {
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MintNumeral(StatsRecipes.rank(index), Modifier.width(44.dp), 26.sp, MintColors.Dim)
        cover(
            LocalCoverRef.current(title),
            false,
            Modifier.width(StatsRecipes.ROW_COVER_DP.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(3.dp)),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BasicText(title.title, style = MintType.title(fonts), maxLines = 2, overflow = TextOverflow.Ellipsis)
            MonoLabel(time)
            ShareBar(share, drawn, MintColors.Bone, 2.dp, Modifier.padding(top = 2.dp))
        }
    }
}

/** A line [thickness] high as wide as the space it is given, filled from the start over [share] of it as [drawn] comes in. */
@Composable
private fun ShareBar(
    share: Float,
    drawn: State<Float>,
    color: Color,
    thickness: Dp,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier.fillMaxWidth().height(thickness)) {
        drawRect(MintColors.Line, size = size)
        drawRect(color, size = Size(size.width * share.coerceIn(0f, 1f) * drawn.value, size.height))
    }
}

@Composable
private fun Switches(
    state: StatsUiState,
    onEvent: (StatsEvent) -> Unit,
) {
    Column(Modifier.padding(top = 36.dp, bottom = 32.dp)) {
        Hairline()
        MintToggleRow(
            stringResource(Res.string.stats_collect),
            state.collectEnabled,
            { onEvent(StatsEvent.SetCollectEnabled(it)) },
            note = stringResource(Res.string.stats_collect_note),
        )
        Hairline()
        MintToggleRow(
            stringResource(Res.string.stats_estimate),
            state.showReadingTimeEstimate,
            { onEvent(StatsEvent.SetShowReadingTimeEstimate(it)) },
            note = stringResource(Res.string.stats_estimate_note),
        )
        Hairline()
    }
}

/** The hour as a 24 hour clock time, the same in every language. */
internal fun hour(hour: Int): String = "${hour.toString().padStart(2, '0')}:00"

/** The change from [lastWeek] to [thisWeek] in whole percent, without its sign. */
internal object WeekChange {
    fun percent(
        thisWeek: Long,
        lastWeek: Long,
    ): Int = if (lastWeek <= 0L) 0 else kotlin.math.round(kotlin.math.abs(thisWeek - lastWeek) * 100.0 / lastWeek).toInt()
}

@Composable
private fun weekday(day: Int): String =
    stringResource(
        when (day) {
            1 -> Res.string.weekday_1
            2 -> Res.string.weekday_2
            3 -> Res.string.weekday_3
            4 -> Res.string.weekday_4
            5 -> Res.string.weekday_5
            6 -> Res.string.weekday_6
            else -> Res.string.weekday_7
        },
    )

@Composable
private fun weekdayShort(day: Int): String =
    stringResource(
        when (day) {
            1 -> Res.string.weekday_short_1
            2 -> Res.string.weekday_short_2
            3 -> Res.string.weekday_short_3
            4 -> Res.string.weekday_short_4
            5 -> Res.string.weekday_short_5
            6 -> Res.string.weekday_short_6
            else -> Res.string.weekday_short_7
        },
    )

/** The year grid's shape, as the state builds it: 53 weeks, levels 1 to 4. */
private const val YEAR_WEEKS = 53
private const val YEAR_LEVELS = 4
