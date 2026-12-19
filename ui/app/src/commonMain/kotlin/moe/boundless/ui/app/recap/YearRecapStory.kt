package moe.boundless.ui.app.recap

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.library.ReadingTime
import moe.boundless.feature.library.tabs.RecapPersona
import moe.boundless.feature.library.tabs.RecapTitle
import moe.boundless.feature.library.tabs.YearRecap
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.history_month_1
import moe.boundless.ui.app.resources.history_month_10
import moe.boundless.ui.app.resources.history_month_11
import moe.boundless.ui.app.resources.history_month_12
import moe.boundless.ui.app.resources.history_month_2
import moe.boundless.ui.app.resources.history_month_3
import moe.boundless.ui.app.resources.history_month_4
import moe.boundless.ui.app.resources.history_month_5
import moe.boundless.ui.app.resources.history_month_6
import moe.boundless.ui.app.resources.history_month_7
import moe.boundless.ui.app.resources.history_month_8
import moe.boundless.ui.app.resources.history_month_9
import moe.boundless.ui.app.resources.recap_busiest_month
import moe.boundless.ui.app.resources.recap_chapters_many
import moe.boundless.ui.app.resources.recap_chapters_one
import moe.boundless.ui.app.resources.recap_close
import moe.boundless.ui.app.resources.recap_days_around_clock
import moe.boundless.ui.app.resources.recap_days_in_a_row
import moe.boundless.ui.app.resources.recap_days_read
import moe.boundless.ui.app.resources.recap_favourite_day
import moe.boundless.ui.app.resources.recap_favourite_hour
import moe.boundless.ui.app.resources.recap_hours
import moe.boundless.ui.app.resources.recap_intro_hint
import moe.boundless.ui.app.resources.recap_intro_line
import moe.boundless.ui.app.resources.recap_persona_early_bird
import moe.boundless.ui.app.resources.recap_persona_lead
import moe.boundless.ui.app.resources.recap_persona_marathoner
import moe.boundless.ui.app.resources.recap_persona_night_owl
import moe.boundless.ui.app.resources.recap_persona_note_early_bird
import moe.boundless.ui.app.resources.recap_persona_note_marathoner
import moe.boundless.ui.app.resources.recap_persona_note_night_owl
import moe.boundless.ui.app.resources.recap_persona_note_steady
import moe.boundless.ui.app.resources.recap_persona_note_streaker
import moe.boundless.ui.app.resources.recap_persona_note_weekend_reader
import moe.boundless.ui.app.resources.recap_persona_steady
import moe.boundless.ui.app.resources.recap_persona_streaker
import moe.boundless.ui.app.resources.recap_persona_weekend_reader
import moe.boundless.ui.app.resources.recap_rhythm_lead
import moe.boundless.ui.app.resources.recap_share
import moe.boundless.ui.app.resources.recap_share_text
import moe.boundless.ui.app.resources.recap_streak_lead
import moe.boundless.ui.app.resources.recap_time_lead
import moe.boundless.ui.app.resources.recap_title
import moe.boundless.ui.app.resources.recap_titles_lead
import moe.boundless.ui.app.resources.recap_titles_word
import moe.boundless.ui.app.resources.recap_top_heading
import moe.boundless.ui.app.resources.recap_top_lead
import moe.boundless.ui.app.resources.recap_top_line
import moe.boundless.ui.app.resources.weekday_1
import moe.boundless.ui.app.resources.weekday_2
import moe.boundless.ui.app.resources.weekday_3
import moe.boundless.ui.app.resources.weekday_4
import moe.boundless.ui.app.resources.weekday_5
import moe.boundless.ui.app.resources.weekday_6
import moe.boundless.ui.app.resources.weekday_7
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintNumeral
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private const val HOUR_MS = 3_600_000L
private const val COUNT_MS = 1_100

/** Tags a test finds the story's parts by. */
public object RecapTags {
    public const val STORY: String = "recap.story"
    public const val CLOSE: String = "recap.close"
    public const val NEXT: String = "recap.next"
    public const val BACK: String = "recap.back"
    public const val SHARE: String = "recap.share"
}

internal enum class RecapPage { Intro, Time, Titles, Top, Rhythm, Streak, Persona }

internal object RecapRules {
    /** The pages [recap] has something for, in order. */
    fun pagesOf(recap: YearRecap): List<RecapPage> =
        buildList {
            add(RecapPage.Intro)
            add(RecapPage.Time)
            add(RecapPage.Titles)
            if (recap.topTitles.isNotEmpty()) add(RecapPage.Top)
            add(RecapPage.Rhythm)
            if (recap.longestStreakDays > 1 || recap.daysRead > 0) add(RecapPage.Streak)
            add(RecapPage.Persona)
        }

    fun hours(ms: Long): Int = (ms / HOUR_MS).toInt()

    /** A reading time as the app writes it everywhere: 3h 41m. */
    fun duration(ms: Long): String = ReadingTime.format(ms)

    private val COMMA_LANGUAGES = setOf("es", "fr", "id", "in", "pt", "ru", "tr")

    /** Hours as days with one decimal: "3.4", or "3,4" where the language writes the point as a comma. */
    fun days(hours: Int): String {
        val tenths = (hours * 10 + 12) / 24
        val point = if (Locale.current.language in COMMA_LANGUAGES) "," else "."
        return "${tenths / 10}$point${tenths % 10}"
    }
}

/** The Year in Boundless story over the whole window. [onShare] gets the line to share, or is null where the host has no share. */
@Composable
public fun YearRecapDialog(
    recap: YearRecap,
    onClose: () -> Unit,
    onShare: ((String) -> Unit)? = null,
    animate: Boolean = true,
) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        YearRecapStory(recap, onClose, onShare, animate)
    }
}

/**
 * The story in Mint: hairline progress over the page, the year as a mono eyebrow, one fitted figure a page. The left third goes back,
 * the rest goes on; the last page carries the share.
 */
@Composable
public fun YearRecapStory(
    recap: YearRecap,
    onClose: () -> Unit,
    onShare: ((String) -> Unit)? = null,
    animate: Boolean = true,
    modifier: Modifier = Modifier,
    startPage: Int = 0,
) {
    val pages = remember(recap) { RecapRules.pagesOf(recap) }
    var index by remember { mutableIntStateOf(startPage) }
    val current = index.coerceIn(0, pages.lastIndex)
    val accent = LocalMintAccent.current
    Box(modifier.fillMaxSize().background(MintColors.Page).testTag(RecapTags.STORY)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                pages.indices.forEach { i ->
                    val lit by animateFloatAsState(if (i <= current) 1f else 0f, tween(if (animate) 400 else 0))
                    Box(Modifier.weight(1f).height(2.dp).background(MintColors.Line)) {
                        Box(Modifier.fillMaxWidth(lit).fillMaxHeight().background(if (i == current) accent else MintColors.Bone))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = MintMetrics.Gutter, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(stringResource(Res.string.recap_title, recap.year), Modifier.weight(1f))
                val close = stringResource(Res.string.recap_close)
                Box(
                    Modifier
                        .size(44.dp)
                        .clickable(onClick = onClose)
                        .semantics { contentDescription = close }
                        .testTag(RecapTags.CLOSE),
                    contentAlignment = Alignment.Center,
                ) { Cross(MintColors.Bone, Modifier.size(14.dp)) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = MintMetrics.Gutter), contentAlignment = Alignment.CenterStart) {
                AnimatedContent(
                    pages[current],
                    transitionSpec = { fadeIn(tween(if (animate) 320 else 0)) togetherWith fadeOut(tween(if (animate) 160 else 0)) },
                    label = "recap-page",
                ) { page ->
                    when (page) {
                        RecapPage.Intro -> IntroPage(recap, animate)
                        RecapPage.Time -> TimePage(recap, animate)
                        RecapPage.Titles -> TitlesPage(recap, animate)
                        RecapPage.Top -> TopPage(recap)
                        RecapPage.Rhythm -> RhythmPage(recap)
                        RecapPage.Streak -> StreakPage(recap, animate)
                        RecapPage.Persona -> PersonaPage(recap, animate)
                    }
                }
                Row(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .tap { if (current > 0) index = current - 1 }
                            .testTag(RecapTags.BACK),
                    )
                    Box(
                        Modifier
                            .weight(2f)
                            .fillMaxHeight()
                            .tap {
                                if (current <
                                    pages.lastIndex
                                ) {
                                    index = current + 1
                                }
                            }.testTag(RecapTags.NEXT),
                    )
                }
            }
            if (pages[current] == RecapPage.Persona && onShare != null) {
                val text =
                    stringResource(
                        Res.string.recap_share_text,
                        recap.year,
                        RecapRules.hours(recap.totalTimeMs),
                        recap.titlesRead,
                        recap.longestStreakDays,
                    )
                Box(Modifier.padding(MintMetrics.Gutter).testTag(RecapTags.SHARE)) {
                    MintButton(stringResource(Res.string.recap_share), { onShare(text) }, Modifier.fillMaxWidth())
                }
            } else {
                Box(Modifier.height(MintMetrics.ButtonHeight + MintMetrics.Gutter * 2))
            }
        }
    }
}

@Composable
private fun Modifier.tap(onTap: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap)

@Composable
private fun Line(
    text: String,
    color: androidx.compose.ui.graphics.Color = MintColors.Body,
    size: Int = 17,
) {
    BasicText(text, style = MintType.body(LocalMintFonts.current).copy(color = color, fontSize = size.sp))
}

/** A whole number that counts up from nought when the page opens, as the fitted headline. */
@Composable
private fun CountUp(
    value: Int,
    animate: Boolean,
) {
    val shown = remember(value) { Animatable(if (animate) 0f else value.toFloat()) }
    LaunchedEffect(value) { if (animate) shown.animateTo(value.toFloat(), tween(COUNT_MS)) }
    FittedHeadline(shown.value.toInt().toString(), largest = 180.sp, animate = false)
}

@Composable
private fun IntroPage(
    recap: YearRecap,
    animate: Boolean,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        FittedHeadline(recap.year.toString(), largest = 200.sp, animate = animate)
        Hairline()
        Line(stringResource(Res.string.recap_intro_line), MintColors.Bone, 20)
        MonoLabel(stringResource(Res.string.recap_intro_hint), Modifier.padding(top = 36.dp), LocalMintAccent.current)
    }
}

@Composable
private fun TimePage(
    recap: YearRecap,
    animate: Boolean,
) {
    val hours = RecapRules.hours(recap.totalTimeMs)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MonoLabel(stringResource(Res.string.recap_time_lead))
        CountUp(hours, animate)
        Line(pluralStringResource(Res.plurals.recap_hours, hours), MintColors.Bone, 24)
        Line(
            if (hours >=
                24
            ) {
                stringResource(Res.string.recap_days_around_clock, RecapRules.days(hours))
            } else {
                RecapRules.duration(recap.totalTimeMs)
            },
        )
    }
}

@Composable
private fun TitlesPage(
    recap: YearRecap,
    animate: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MonoLabel(stringResource(Res.string.recap_titles_lead))
        CountUp(recap.titlesRead, animate)
        Line(stringResource(Res.string.recap_titles_word), MintColors.Bone, 24)
        Line(
            if (recap.chaptersRead == 1) {
                stringResource(Res.string.recap_chapters_one)
            } else {
                stringResource(Res.string.recap_chapters_many, recap.chaptersRead)
            },
            LocalMintAccent.current,
            20,
        )
    }
}

@Composable
private fun TopPage(recap: YearRecap) {
    val top = recap.topTitle ?: return
    val cover = LocalCover.current
    val fonts = LocalMintFonts.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MonoLabel(stringResource(Res.string.recap_top_lead))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Bottom) {
            Box(
                Modifier
                    .width(132.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(3.dp))
                    .background(MintColors.Raised),
            ) {
                cover(remember(top) { recapCover(top) }, false, Modifier.fillMaxSize())
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(
                    top.title,
                    style = MintType.title(fonts).copy(color = MintColors.Bone, fontSize = 24.sp, lineHeight = 29.sp),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Line(stringResource(Res.string.recap_top_line, RecapRules.duration(top.timeReadMs), top.chapters))
            }
        }
        Hairline()
        recap.topTitles.drop(1).forEachIndexed { i, title ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MonoLabel("${i + 2}", Modifier.width(18.dp), LocalMintAccent.current)
                BasicText(
                    title.title,
                    Modifier.weight(1f),
                    style = MintType.body(fonts).copy(color = MintColors.Bone),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MonoLabel(RecapRules.duration(title.timeReadMs))
            }
        }
    }
}

private fun recapCover(top: RecapTitle): ImageRef? =
    top.coverUrl?.takeIf { it.isNotBlank() }?.let { ImageRef(it, top.series.sourceId, top.coverHeaders) }

@Composable
private fun RhythmPage(recap: YearRecap) {
    val peak = (recap.monthsMs.maxOrNull() ?: 1L).coerceAtLeast(1L)
    val accent = LocalMintAccent.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MonoLabel(stringResource(Res.string.recap_rhythm_lead))
        recap.busiestMonth?.let { month ->
            BasicText(
                stringResource(Res.string.recap_busiest_month, stringResource(monthName(month))),
                style = MintType.title(LocalMintFonts.current).copy(color = MintColors.Bone, fontSize = 30.sp, lineHeight = 36.sp),
            )
        }
        Row(
            Modifier.fillMaxWidth().height(170.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            recap.monthsMs.forEachIndexed { i, ms ->
                Column(
                    Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(maxOf(ms.toFloat() / peak * 140f, 2f).dp)
                            .background(if (i + 1 == recap.busiestMonth) accent else MintColors.Line),
                    )
                    MonoLabel(stringResource(monthName(i + 1)).take(1))
                }
            }
        }
        Hairline()
        recap.busiestWeekday?.let {
            Line(
                stringResource(Res.string.recap_favourite_day, stringResource(weekdayName(it))),
                MintColors.Bone,
                20,
            )
        }
        recap.busiestHour?.let { Line(stringResource(Res.string.recap_favourite_hour, "${it.toString().padStart(2, '0')}:00")) }
    }
}

@Composable
private fun StreakPage(
    recap: YearRecap,
    animate: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MonoLabel(stringResource(Res.string.recap_streak_lead))
        CountUp(recap.longestStreakDays, animate)
        Line(stringResource(Res.string.recap_days_in_a_row), MintColors.Bone, 24)
        Line(pluralStringResource(Res.plurals.recap_days_read, recap.daysRead, recap.daysRead))
        RecapGrid(recap, Modifier.padding(top = 12.dp))
    }
}

/** The year as weeks of days: a square for each, lit by how much was read, the accent at the most. */
@Composable
private fun RecapGrid(
    recap: YearRecap,
    modifier: Modifier = Modifier,
) {
    val weeks = recap.grid.weeks
    if (weeks.isEmpty()) return
    val accent = LocalMintAccent.current
    Canvas(modifier.fillMaxWidth().aspectRatio(weeks.size / 7f)) {
        val gap = 2.dp.toPx()
        val cell = (size.width - gap * (weeks.size - 1)) / weeks.size
        weeks.forEachIndexed { column, week ->
            week.forEachIndexed { row, day ->
                if (!day.isFuture) {
                    val color =
                        when {
                            day.level == 0 -> MintColors.Line
                            day.level >= 4 -> accent
                            else -> MintColors.Bone.copy(alpha = 0.25f + 0.2f * day.level)
                        }
                    drawRoundRect(
                        color,
                        topLeft = Offset(column * (cell + gap), row * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(1.dp.toPx()),
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonaPage(
    recap: YearRecap,
    animate: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        MonoLabel(stringResource(Res.string.recap_persona_lead))
        FittedHeadline(stringResource(personaName(recap.persona)), largest = 96.sp, animate = animate)
        Line(stringResource(personaNote(recap.persona)), MintColors.Bone, 18)
        Hairline()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            RecapRules.hours(recap.totalTimeMs).let { hours ->
                Stat(hours.toString(), pluralStringResource(Res.plurals.recap_hours, hours), Modifier.weight(1f))
            }
            Stat(recap.titlesRead.toString(), stringResource(Res.string.recap_titles_word), Modifier.weight(1f))
            Stat(recap.longestStreakDays.toString(), stringResource(Res.string.recap_days_in_a_row), Modifier.weight(1f))
        }
        if (recap.topTitles.isNotEmpty()) {
            Hairline()
            MonoLabel(stringResource(Res.string.recap_top_heading))
            recap.topTitles.take(3).forEachIndexed { i, title ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    MonoLabel("${i + 1}", Modifier.width(18.dp), LocalMintAccent.current)
                    BasicText(
                        title.title,
                        style = MintType.body(LocalMintFonts.current).copy(color = MintColors.Bone),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        RecapGrid(recap, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Stat(
    number: String,
    label: String,
    modifier: Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MintNumeral(number, size = 36.sp)
        MonoLabel(label, maxLines = 2)
    }
}

private fun monthName(month: Int): StringResource =
    when (month) {
        1 -> Res.string.history_month_1
        2 -> Res.string.history_month_2
        3 -> Res.string.history_month_3
        4 -> Res.string.history_month_4
        5 -> Res.string.history_month_5
        6 -> Res.string.history_month_6
        7 -> Res.string.history_month_7
        8 -> Res.string.history_month_8
        9 -> Res.string.history_month_9
        10 -> Res.string.history_month_10
        11 -> Res.string.history_month_11
        else -> Res.string.history_month_12
    }

private fun weekdayName(day: Int): StringResource =
    when (day) {
        1 -> Res.string.weekday_1
        2 -> Res.string.weekday_2
        3 -> Res.string.weekday_3
        4 -> Res.string.weekday_4
        5 -> Res.string.weekday_5
        6 -> Res.string.weekday_6
        else -> Res.string.weekday_7
    }

private fun personaName(persona: RecapPersona): StringResource =
    when (persona) {
        RecapPersona.Streaker -> Res.string.recap_persona_streaker
        RecapPersona.Marathoner -> Res.string.recap_persona_marathoner
        RecapPersona.NightOwl -> Res.string.recap_persona_night_owl
        RecapPersona.EarlyBird -> Res.string.recap_persona_early_bird
        RecapPersona.WeekendReader -> Res.string.recap_persona_weekend_reader
        RecapPersona.Steady -> Res.string.recap_persona_steady
    }

private fun personaNote(persona: RecapPersona): StringResource =
    when (persona) {
        RecapPersona.Streaker -> Res.string.recap_persona_note_streaker
        RecapPersona.Marathoner -> Res.string.recap_persona_note_marathoner
        RecapPersona.NightOwl -> Res.string.recap_persona_note_night_owl
        RecapPersona.EarlyBird -> Res.string.recap_persona_note_early_bird
        RecapPersona.WeekendReader -> Res.string.recap_persona_note_weekend_reader
        RecapPersona.Steady -> Res.string.recap_persona_note_steady
    }
