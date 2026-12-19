package moe.boundless.kmp.reader.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import moe.boundless.core.model.reader.DimmerColor
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelPreset
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.storedName
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.kmp.reader.novel.NovelFontFaces
import moe.boundless.kmp.reader.novel.NovelMetrics
import moe.boundless.kmp.ui.panel.SectionEyebrow
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.panel
import kotlin.math.max

/**
 * What the preview draws, read from the rows of the Novels page, so it follows every change made there. Pure: a test builds one from
 * a state and checks the numbers. The page is the reader's rule: the dark page while Auto Dark Page is on and the reader is in the
 * dark, else the page chosen; [showsDark] says which of the two the card is drawing, so both can be looked at.
 */
internal data class NovelPreviewStyle(
    val font: NovelFont = NovelFont.System,
    /** Percent of the body size. */
    val fontSize: Double = 100.0,
    val lineSpacing: Double = 1.0,
    val paragraphSpacing: Double = 14.0,
    val margins: Double = 100.0,
    val marginsVertical: Double = 100.0,
    val justify: Boolean = false,
    val firstLineIndent: Boolean = false,
    /** The page chosen in the Page row. */
    val lightPage: TextBackground = TextBackground.Paper,
    /** The page chosen in the Dark page row. */
    val darkPage: TextBackground = TextBackground.Dark,
    /** Whether Auto Dark Page is on, so there is a second page to look at. */
    val autoDark: Boolean = false,
    /** Whether the card draws the dark page. It only counts while [autoDark] is on. */
    val showsDark: Boolean = false,
    /** 0 to 1, and 0 while the dimmer is off. */
    val dim: Double = 0.0,
    val dimColor: DimmerColor = DimmerColor.Black,
    /** Whether the window is a large one (a tablet, a fold opened), which reads at 18 and not 16. */
    val largeWindow: Boolean = false,
) {
    /** The page the card draws. */
    val page: TextBackground get() = if (autoDark && showsDark) darkPage else lightPage

    /** The size of the text in sp, as the reader works it out: the body size of the window, the percent and the face's own scale. */
    val points: Double get() = NovelMetrics.textSizeSp(NovelReaderSettings(font = font, fontSize = fontSize), largeWindow)

    /** The sample as the reader would lay it out, indent included. */
    val paragraphs: List<String> get() = if (firstLineIndent) SAMPLE.map { INDENT + it } else SAMPLE

    /** The padding left and right in a card [widthDp] wide, which is the reader's rule: a margin on a phone, a capped column on a tablet. */
    fun side(widthDp: Double): Double =
        max(
            NovelMetrics.sideMargin(NovelReaderSettings(margins = margins)),
            (widthDp - NovelMetrics.measure(NovelReaderSettings(margins = margins), largeWindow)) / 2,
        )

    /** Whether the page already looks like [preset], so its card can say so. */
    fun matches(preset: NovelPreset): Boolean =
        font == preset.font &&
            lightPage == preset.page &&
            kotlin.math.abs(fontSize - preset.fontSize) < 0.5 &&
            kotlin.math.abs(lineSpacing - preset.lineSpacing) < 0.05 &&
            kotlin.math.abs(paragraphSpacing - preset.paragraphSpacing) < 0.5 &&
            kotlin.math.abs(margins - preset.margins) < 0.5 &&
            justify == preset.justify &&
            firstLineIndent == preset.firstLineIndent

    companion object {
        /** Two em spaces, the indent the reader puts before a paragraph. */
        const val INDENT: String = "\u2003\u2003"

        /** The paragraphs of the sample, in the voice of a book. The reader draws a chapter as its paragraphs and nothing else, so there is no heading. */
        val SAMPLE: List<String> =
            listOf(
                "Call me Ishmael. Some years ago, never mind how long precisely, having little or no money in my purse, and nothing " +
                    "particular to interest me on shore, I thought I would sail about a little and see the watery part of the world.",
                "It is a way I have of driving off the spleen and regulating the circulation.",
            )

        /** The style of the Novels rows in [state]; a row the page does not list keeps the default. */
        fun of(
            state: ReadingSettingsUiState,
            showsDark: Boolean,
            largeWindow: Boolean = false,
        ): NovelPreviewStyle {
            fun row(id: String): SettingRow? = state.sections.firstNotNullOfOrNull { s -> s.rows.firstOrNull { it.id == id } }

            fun number(
                id: String,
                fallback: Double,
            ): Double = (row(id) as? SettingRow.Slider)?.value ?: fallback

            fun flag(
                id: String,
                fallback: Boolean,
            ): Boolean = (row(id) as? SettingRow.Toggle)?.value ?: fallback

            fun choice(id: String): String? = (row(id) as? SettingRow.Choice)?.selected

            return NovelPreviewStyle(
                font = choice("font")?.let(::font) ?: NovelFont.System,
                fontSize = number("fontSize", 100.0),
                lineSpacing = number("lineSpacing", 1.0),
                paragraphSpacing = number("paragraphSpacing", 14.0),
                margins = number("margins", 100.0),
                marginsVertical = number("marginsVertical", 100.0),
                justify = flag("justify", false),
                firstLineIndent = flag("firstLineIndent", false),
                lightPage = choice("textBackground")?.let(::page) ?: TextBackground.Paper,
                darkPage = choice("darkPage")?.let(::page) ?: TextBackground.Dark,
                autoDark = flag("autoDarkPage", false),
                showsDark = showsDark,
                dim = if (flag("dimmerEnabled", false)) number("dimmerOpacity", 40.0) / 100.0 else 0.0,
                dimColor = choice("dimmerColor")?.let(::dimmer) ?: DimmerColor.Black,
                largeWindow = largeWindow,
            )
        }

        fun font(stored: String): NovelFont? = NovelFont.entries.firstOrNull { it.storedName == stored }

        fun page(stored: String): TextBackground? = TextBackground.entries.firstOrNull { it.storedName == stored }

        fun dimmer(stored: String): DimmerColor? = DimmerColor.entries.firstOrNull { it.storedName == stored }
    }
}

private val CARD_HEIGHT = 176.dp
private val CARD_HEIGHT_LARGE = 230.dp

/** Half the width of a card, in pixels at a typical density, so the centring leans the right way. */
private const val CHIP_HALF_PX: Int = 150
private val CARD_SHAPE = RoundedCornerShape(20.dp)

/**
 * The page a reader will see: the chosen face, size, spacing, margins, page colour and dimmer on a few lines of a book, drawn with
 * the reader's own paragraph views, so a line breaks where the reader breaks it. It sits above the Novels settings so a change is
 * seen as it is made. While Auto Dark Page is on a small switch in its corner turns the card between the light page and the dark
 * one, so both can be judged; [chooseDark] says which was asked for.
 */
@Composable
internal fun NovelPreviewCard(
    style: NovelPreviewStyle,
    modifier: Modifier = Modifier,
    chooseDark: ((Boolean) -> Unit)? = null,
) {
    val page = Color(style.page.background)
    val description = rememberSettingText("reader_settings_ui_preview") ?: "Preview"
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(if (style.largeWindow) CARD_HEIGHT_LARGE else CARD_HEIGHT)
                .clip(CARD_SHAPE)
                .background(page)
                .border(BorderStroke(1.dp, MaterialTheme.panel.border), CARD_SHAPE)
                .semantics { contentDescription = description }
                .tag(ReaderSettingsTags.PREVIEW),
    ) {
        val widthDp = maxWidth.value.toDouble()
        AndroidView(
            factory = { NovelPreviewColumn(it) },
            update = { it.show(style, widthDp) },
            modifier = Modifier.fillMaxWidth().padding(vertical = (16.0 * style.marginsVertical / 100.0).dp),
        )
        if (style.dim > 0.0) {
            Box(Modifier.matchParentSize().background(Color(style.dimColor.argb).copy(alpha = style.dim.toFloat())))
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(28.dp)
                .background(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page))),
        )
        if (style.autoDark && chooseDark != null) {
            // Under the sample, where the page is empty and the text fades away, so the switch never covers a line.
            PageSwitch(dark = style.showsDark, choose = chooseDark, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
    }
}

/**
 * The corner switch of the card: the light page or the dark one. It is a look at the other page, not a setting, so nothing is saved;
 * editing the Page row or the Dark page row turns the card to that page by itself.
 */
@Composable
private fun PageSwitch(
    dark: Boolean,
    choose: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val shape = RoundedCornerShape(50)
    Row(
        modifier =
            modifier
                .clip(shape)
                .background(theme.surfaceSolid.copy(alpha = 0.86f), shape)
                .border(BorderStroke(1.dp, theme.border), shape)
                .padding(3.dp)
                .tag(ReaderSettingsTags.PREVIEW_SWITCH),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        PageSwitchSegment(
            selected = !dark,
            icon = Icons.Filled.LightMode,
            name =
                rememberSettingText("reader_settings_ui_preview_light") ?: "Light page",
        ) { choose(false) }
        PageSwitchSegment(
            selected = dark,
            icon = Icons.Filled.DarkMode,
            name =
                rememberSettingText("reader_settings_ui_preview_dark") ?: "Dark page",
        ) { choose(true) }
    }
}

@Composable
private fun PageSwitchSegment(
    selected: Boolean,
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onClick)
                .semantics {
                    role = Role.RadioButton
                    this.selected = selected
                    contentDescription = name
                }.size(width = 36.dp, height = 30.dp)
                .clip(shape)
                .background(if (selected) theme.accent.tint else Color.Transparent, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (selected) theme.accent.onAccent else theme.textMuted,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** The strip of cards a gallery row shows: [content] in a row that scrolls sideways. */
@Composable
private fun <T> Strip(
    items: List<T>,
    key: (T) -> Any,
    spacing: Int,
    selected: Int = -1,
    content: @Composable (T) -> Unit,
) {
    val state = rememberLazyListState()
    // The card in force is brought into view, centred when it can be.
    LaunchedEffect(selected) {
        if (selected >= 0) state.animateScrollToItem(selected, scrollOffset = -(state.layoutInfo.viewportSize.width / 2 - CHIP_HALF_PX))
    }
    LazyRow(
        state = state,
        horizontalArrangement = Arrangement.spacedBy(spacing.dp),
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
    ) {
        items(items, key = key) { content(it) }
    }
}

/**
 * The faces of the novel reader as a strip of cards: each shows "Aa" in its own face on the page the reader has chosen, with its
 * name under it, so the face is judged by looking at it.
 */
@Composable
internal fun FontGalleryRow(
    row: SettingRow.Choice,
    title: String,
    summary: String,
    page: TextBackground,
    onEvent: (ReadingSettingsEvent) -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val context = LocalContext.current
    SettingsRow(
        label = title,
        modifier = modifier,
        subtitle = summary.ifEmpty { null },
        below = {
            Strip(row.options, key = { it.id }, spacing = 10, selected = row.options.indexOfFirst { it.id == row.selected }) { option ->
                val font = NovelPreviewStyle.font(option.id) ?: NovelFont.System
                val family = remember(font) { FontFamily(NovelFontFaces.typeface(context, font)) }
                val selected = option.id == row.selected
                val name = optionName(row.id, option.id)
                val ink = Color(page.foreground)
                Column(
                    modifier =
                        Modifier
                            .width(104.dp)
                            .height(78.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(page.background))
                            .border(
                                BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) theme.accent.tint else theme.border),
                                RoundedCornerShape(14.dp),
                            ).clickable { onEvent(ReadingSettingsEvent.SetChoice(row.id, option.id)) }
                            .semantics {
                                role = Role.RadioButton
                                this.selected = selected
                                contentDescription = name
                            }.tag(ReaderSettingsTags.option(row.id, option.id)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(text = "Aa", style = TextStyle(fontFamily = family, fontSize = (30 * font.sizeScale).sp, color = ink))
                    Text(
                        text = name,
                        style =
                            TextStyle(
                                color = ink.copy(alpha = 0.75f),
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        },
        isLast = isLast,
        role = null,
    )
}

/**
 * The pages of the novel reader as a row of round swatches: each is the page's colour with an "A" in its ink, and its name under it.
 * Every page is in view at once, in equal cells, so none is hidden past the edge of the row. The same row serves the Page row and the
 * dark page row.
 */
@Composable
internal fun PageSwatchRow(
    row: SettingRow.Choice,
    title: String,
    summary: String,
    onEvent: (ReadingSettingsEvent) -> Unit,
    isLast: Boolean,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    SettingsRow(
        label = title,
        modifier = modifier,
        subtitle = summary.ifEmpty { null },
        below = {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                val count = row.options.size.coerceAtLeast(1)
                // Five fill a phone's row and two sit at its start; a cell never grows past what looks right.
                val cell = minOf(SWATCH_CELL_MAX, (maxWidth - SWATCH_GAP * (count - 1)) / count)
                Row(horizontalArrangement = Arrangement.spacedBy(SWATCH_GAP)) {
                    row.options.forEach { option ->
                        val page = NovelPreviewStyle.page(option.id) ?: TextBackground.Paper
                        val selected = option.id == row.selected
                        val name = optionName(row.id, option.id)
                        Column(
                            modifier =
                                Modifier
                                    .width(cell)
                                    .clickable { onEvent(ReadingSettingsEvent.SetChoice(row.id, option.id)) }
                                    .semantics {
                                        role = Role.RadioButton
                                        this.selected = selected
                                        contentDescription = name
                                    }.tag(ReaderSettingsTags.option(row.id, option.id)),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .size(minOf(SWATCH_SIZE, cell))
                                        .border(BorderStroke(if (selected) 2.5.dp else 0.dp, theme.accent.tint), CircleShape)
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(Color(page.background))
                                        .border(BorderStroke(1.dp, theme.border), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "A",
                                    style =
                                        TextStyle(
                                            color = Color(page.foreground),
                                            fontSize = 19.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFamily = FontFamily.Serif,
                                        ),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = name,
                                style =
                                    TextStyle(
                                        color = if (selected) theme.text else theme.textMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        isLast = isLast,
        role = null,
    )
}

private val SWATCH_CELL_MAX = 76.dp
private val SWATCH_SIZE = 52.dp
private val SWATCH_GAP = 6.dp

/**
 * Ready made looks for the novel page as a strip of small pages: each in its own face, page and ink, with its name under it. A tap
 * puts the whole look on the reader, and the sliders below can still move any part of it.
 */
@Composable
internal fun NovelPresetStrip(
    style: NovelPreviewStyle,
    onEvent: (ReadingSettingsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.panel
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxWidth().tag(ReaderSettingsTags.PRESETS)) {
        SectionEyebrow(label = rememberSettingText("reader_settings_presets") ?: "Looks")
        Strip(
            NovelPreset.entries,
            key = { it.name },
            spacing = 10,
            selected = NovelPreset.entries.indexOfFirst { style.matches(it) },
        ) { preset ->
            val family = remember(preset.font) { FontFamily(NovelFontFaces.typeface(context, preset.font)) }
            val selected = style.matches(preset)
            val name = rememberSettingText("reader_settings_preset_" + preset.storedName) ?: preset.name
            val ink = Color(preset.page.foreground)
            Column(
                modifier =
                    Modifier
                        .width(92.dp)
                        .height(68.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(preset.page.background))
                        .border(
                            BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) theme.accent.tint else theme.border),
                            RoundedCornerShape(14.dp),
                        ).clickable { onEvent(ReadingSettingsEvent.ApplyNovelPreset(preset)) }
                        .semantics {
                            role = Role.RadioButton
                            this.selected = selected
                            contentDescription = name
                        }.tag(ReaderSettingsTags.preset(preset.storedName)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(text = "Aa", style = TextStyle(fontFamily = family, fontSize = (26 * preset.font.sizeScale).sp, color = ink))
                Text(
                    text = name,
                    style =
                        TextStyle(
                            color = ink.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
        }
    }
}
