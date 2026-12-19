package moe.boundless.ui.app.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.MarkColor
import moe.boundless.core.model.reader.MarkStyle
import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.core.model.reader.novel.ExcerptCard
import moe.boundless.core.model.reader.novel.ExcerptTemplate
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ShareCardRequest
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.redit_color_blue
import moe.boundless.ui.app.resources.redit_color_green
import moe.boundless.ui.app.resources.redit_color_orange
import moe.boundless.ui.app.resources.redit_color_pink
import moe.boundless.ui.app.resources.redit_color_yellow
import moe.boundless.ui.app.resources.redit_font_atkinson_hyperlegible
import moe.boundless.ui.app.resources.redit_font_comic_neue
import moe.boundless.ui.app.resources.redit_font_coming_soon
import moe.boundless.ui.app.resources.redit_font_crimson_text
import moe.boundless.ui.app.resources.redit_font_dyslexia_friendly
import moe.boundless.ui.app.resources.redit_font_kalam
import moe.boundless.ui.app.resources.redit_font_lexend
import moe.boundless.ui.app.resources.redit_font_libre_baskerville
import moe.boundless.ui.app.resources.redit_font_literary_serif
import moe.boundless.ui.app.resources.redit_font_monospaced
import moe.boundless.ui.app.resources.redit_font_nunito
import moe.boundless.ui.app.resources.redit_font_patrick_hand
import moe.boundless.ui.app.resources.redit_font_serif
import moe.boundless.ui.app.resources.redit_font_system
import moe.boundless.ui.app.resources.redit_mark_highlight
import moe.boundless.ui.app.resources.redit_mark_note
import moe.boundless.ui.app.resources.redit_page_amber
import moe.boundless.ui.app.resources.redit_page_black
import moe.boundless.ui.app.resources.redit_page_dark
import moe.boundless.ui.app.resources.redit_page_dawn
import moe.boundless.ui.app.resources.redit_page_dusk
import moe.boundless.ui.app.resources.redit_page_forest
import moe.boundless.ui.app.resources.redit_page_gray
import moe.boundless.ui.app.resources.redit_page_harbor
import moe.boundless.ui.app.resources.redit_page_lavender
import moe.boundless.ui.app.resources.redit_page_mint
import moe.boundless.ui.app.resources.redit_page_paper
import moe.boundless.ui.app.resources.redit_page_rose
import moe.boundless.ui.app.resources.redit_page_sepia
import moe.boundless.ui.app.resources.redit_page_slate
import moe.boundless.ui.app.resources.redit_page_solarized
import moe.boundless.ui.app.resources.redit_page_solarizeddark
import moe.boundless.ui.app.resources.redit_page_white
import moe.boundless.ui.app.resources.redit_share_failed
import moe.boundless.ui.app.resources.redit_share_font
import moe.boundless.ui.app.resources.redit_share_name_label
import moe.boundless.ui.app.resources.redit_share_page
import moe.boundless.ui.app.resources.redit_share_preview
import moe.boundless.ui.app.resources.redit_share_send
import moe.boundless.ui.app.resources.redit_share_template
import moe.boundless.ui.app.resources.redit_share_template_folio
import moe.boundless.ui.app.resources.redit_share_template_margin
import moe.boundless.ui.app.resources.redit_share_template_plain
import moe.boundless.ui.app.resources.redit_share_title
import moe.boundless.ui.app.resources.redit_style_highlighter
import moe.boundless.ui.app.resources.redit_style_underline
import moe.boundless.ui.app.resources.redit_style_wavy
import moe.boundless.ui.app.resources.rmarks_counter
import moe.boundless.ui.app.resources.rmarks_delete
import moe.boundless.ui.app.resources.rmarks_note_hint
import moe.boundless.ui.app.resources.rsheet_done
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the novel editors: the mark editor and the Share as Card editor. */
public object EditorTags {
    public const val MARK_SHEET: String = "reader_mark_sheet"
    public const val MARK_NOTE: String = "reader_mark_note"
    public const val MARK_DELETE: String = "reader_mark_delete"
    public const val SHARE_SHEET: String = "reader_share_card"
    public const val SHARE_PREVIEW: String = "reader_share_preview"
    public const val SHARE_NAME: String = "reader_share_name"
    public const val SHARE_SEND: String = "reader_share_send"

    public fun markColor(name: String): String = "reader_mark_color_$name"

    public fun markStyle(name: String): String = "reader_mark_style_$name"

    public fun shareTemplate(name: String): String = "reader_share_template_$name"

    public fun shareFont(name: String): String = "reader_share_font_$name"

    public fun sharePage(name: String): String = "reader_share_page_$name"
}

/** The note rules of the editors: the store's limit, and what is saved of a typed text. Pure. */
public object NoteText {
    /** The longest note, in characters. */
    public const val LIMIT: Int = NovelMark.NOTE_MAX

    /** What a field keeps of a typed or pasted text: no more than [LIMIT] characters. */
    public fun limit(typed: String): String = if (typed.length <= LIMIT) typed else typed.take(LIMIT)

    /** The text to save for [typed]: trimmed, so a blank note clears it. */
    public fun toSave(typed: String): String = limit(typed).trim()

    /** Whether the counter warns: within a tenth of the limit. */
    public fun nearLimit(typed: String): Boolean = typed.length >= LIMIT - LIMIT / WARN_DIVISOR

    private const val WARN_DIVISOR = 10
}

/** What the Share as Card editor has chosen. It starts from the reader's own font and page and is not kept. */
public data class ShareCardChoice(
    val template: ExcerptTemplate,
    val font: NovelFont,
    val page: TextBackground,
    /** What was typed, at most [ExcerptCard.NAME_MAX] characters. A blank name prints the default. */
    val name: String,
) {
    /** The name as typed, cut to the limit. */
    public fun withName(typed: String): ShareCardChoice = copy(name = typed.take(ExcerptCard.NAME_MAX))

    /** The first choice of an editor opened in a reader set up as [settings], in a dark app or a light one. */
    public companion object {
        public fun initial(
            settings: NovelReaderSettings,
            appIsDark: Boolean,
        ): ShareCardChoice = ShareCardChoice(ExcerptTemplate.Plain, settings.font, settings.effectiveBackground(appIsDark), "")

        /** Whether the Share button can act: there is a quote to print. */
        public fun canShare(request: ShareCardRequest): Boolean = ExcerptCard.quote(listOf(request.quote)).isNotBlank()
    }
}

private const val QUOTE_LINES = 3
private const val NOTE_LINES_HEIGHT = 96
private const val PREVIEW_MAX_HEIGHT = 340
private const val DISABLED_ALPHA = 0.4f

/**
 * The editor a tap on a mark opens, in Mint: the colour, the style, the note and delete. The colour and the style apply as they are
 * picked, each as an `EditMark`; the note is saved when the editor closes, however it closes, unless the mark went with it. A mark
 * that is gone (deleted elsewhere) closes the editor.
 */
@Composable
public fun MintMarkEditor(
    mark: NovelMark?,
    onEvent: (ReaderEvent) -> Unit,
    onClose: () -> Unit,
    animate: Boolean = true,
) {
    if (mark == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    val fonts = LocalMintFonts.current
    val id = mark.id
    var note by remember(id) { mutableStateOf(mark.note) }
    val finish = {
        val text = NoteText.toSave(note)
        if (text != mark.note) onEvent(ReaderEvent.EditMark(id, note = text))
        onClose()
    }
    MintSheet(
        finish,
        Modifier.testTag(EditorTags.MARK_SHEET),
        stringResource(if (mark.kind == MarkKind.Note) Res.string.redit_mark_note else Res.string.redit_mark_highlight),
        stringResource(Res.string.rsheet_done),
        animate,
    ) {
        if (mark.quote.isNotEmpty()) {
            BasicText(
                mark.quote,
                Modifier.padding(top = 12.dp),
                style = MintType.body(fonts).copy(color = MintColors.Dim, fontStyle = FontStyle.Italic),
                maxLines = QUOTE_LINES,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            for (color in MarkColor.entries) {
                val name = colorName(color)
                val picked = color == mark.color
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .border(2.dp, if (picked) MintColors.Bone else Color.Transparent, CircleShape)
                        .semantics {
                            role = Role.Button
                            selected = picked
                            contentDescription = name
                        }.clickable { onEvent(ReaderEvent.EditMark(id, color = color)) }
                        .testTag(EditorTags.markColor(color.name)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(Color(color.argb)))
                }
            }
        }
        val styles = MarkStyle.entries.associateWith { styleName(it) }
        MintChoices(
            MarkStyle.entries,
            mark.style,
            { styles.getValue(it) },
            { onEvent(ReaderEvent.EditMark(id, style = it)) },
            Modifier.padding(bottom = 8.dp),
            optionModifier = { Modifier.testTag(EditorTags.markStyle(it.name)) },
        )
        MintTextField(
            note,
            { note = NoteText.limit(it) },
            placeholder = stringResource(Res.string.rmarks_note_hint),
            singleLine = false,
            fieldModifier = Modifier.heightIn(min = NOTE_LINES_HEIGHT.dp).testTag(EditorTags.MARK_NOTE),
        )
        MonoLabel(
            stringResource(Res.string.rmarks_counter, note.length, NoteText.LIMIT),
            Modifier.padding(top = 4.dp),
            if (NoteText.nearLimit(note)) MintColors.Error else MintColors.Dim,
        )
        MintTextAction(
            stringResource(Res.string.rmarks_delete),
            {
                onEvent(ReaderEvent.RemoveMark(id))
                onClose()
            },
            Modifier.padding(top = 8.dp).testTag(EditorTags.MARK_DELETE),
            tone = MintTone.Error,
        )
    }
}

/** The note editor of the selection menu in Mint: the quoted text, a field held to the store's limit, Cancel and Save. */
@Composable
public fun MintSelectionNote(
    quote: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit,
    animate: Boolean = true,
) {
    NoteDialog(
        NovelMark(id = "selection", chapterId = "", kind = MarkKind.Note, quote = quote),
        animate,
        canSaveBlank = false,
        onDismiss = onCancel,
        onSave = onSave,
    )
}

/**
 * The Share as Card editor in Mint: a live preview of the card, the templates, the fourteen fonts, the page colours, a name for the
 * footer and Share. The card is drawn by the platform: [preview] gives the picture for a choice, [onShare] draws and shares it. The
 * choice starts from the reader's own font and page and is not kept.
 */
@Composable
public fun MintShareCardEditor(
    request: ShareCardRequest,
    settings: NovelReaderSettings,
    preview: (ShareCardChoice) -> ImageBitmap?,
    onShare: (ShareCardChoice) -> Unit,
    onClose: () -> Unit,
    busy: Boolean = false,
    failed: Boolean = false,
    animate: Boolean = true,
    /** Each font's own face, to show its name in; null keeps the plain label. */
    fontFamily: (NovelFont) -> FontFamily? = { null },
) {
    val dark = isSystemInDarkTheme()
    var choice by remember { mutableStateOf(ShareCardChoice.initial(settings, dark)) }
    val image = remember(choice, request) { preview(choice) }
    val canShare = ShareCardChoice.canShare(request) && !busy
    MintSheet(
        onClose,
        Modifier.testTag(EditorTags.SHARE_SHEET),
        stringResource(Res.string.redit_share_title),
        stringResource(Res.string.rsheet_done),
        animate,
    ) {
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(
                    image,
                    stringResource(Res.string.redit_share_preview),
                    Modifier
                        .heightIn(max = PREVIEW_MAX_HEIGHT.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .testTag(EditorTags.SHARE_PREVIEW),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        MonoLabel(stringResource(Res.string.redit_share_template))
        val templates = ExcerptTemplate.entries.associateWith { templateName(it) }
        MintChoices(
            ExcerptTemplate.entries,
            choice.template,
            { templates.getValue(it) },
            { choice = choice.copy(template = it) },
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            optionModifier = { Modifier.testTag(EditorTags.shareTemplate(it.name)) },
        )
        MonoLabel(stringResource(Res.string.redit_share_font))
        val fontNames = NovelFont.entries.associateWith { fontName(it) }
        MintChoices(
            NovelFont.entries,
            choice.font,
            { fontNames.getValue(it) },
            { choice = choice.copy(font = it) },
            Modifier.padding(top = 4.dp, bottom = 12.dp),
            optionModifier = { Modifier.testTag(EditorTags.shareFont(it.name)) },
            labelFont = fontFamily,
        )
        MonoLabel(stringResource(Res.string.redit_share_page))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (page in TextBackground.entries) {
                val name = pageName(page)
                val picked = page == choice.page
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(page.background))
                        .border(if (picked) 3.dp else 1.dp, if (picked) LocalMintAccent.current else MintColors.Line, CircleShape)
                        .semantics {
                            role = Role.Button
                            selected = picked
                            contentDescription = name
                        }.clickable { choice = choice.copy(page = page) }
                        .testTag(EditorTags.sharePage(page.name)),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        "A",
                        style = MintType.body(LocalMintFonts.current).copy(color = Color(page.foreground), fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
        MintTextField(
            choice.name,
            { choice = choice.withName(it) },
            Modifier.padding(top = 8.dp),
            label = stringResource(Res.string.redit_share_name_label),
            placeholder = ExcerptCard.DEFAULT_READER_NAME,
            isError = failed,
            fieldModifier = Modifier.testTag(EditorTags.SHARE_NAME),
        )
        if (failed) MonoLabel(stringResource(Res.string.redit_share_failed), Modifier.padding(top = 4.dp), MintColors.Error)
        MintButton(
            stringResource(Res.string.redit_share_send),
            { if (canShare) onShare(choice) },
            Modifier.padding(top = 16.dp).alpha(if (canShare) 1f else DISABLED_ALPHA).testTag(EditorTags.SHARE_SEND),
        )
    }
}

@Composable
private fun colorName(color: MarkColor): String =
    stringResource(
        when (color) {
            MarkColor.Yellow -> Res.string.redit_color_yellow
            MarkColor.Green -> Res.string.redit_color_green
            MarkColor.Blue -> Res.string.redit_color_blue
            MarkColor.Pink -> Res.string.redit_color_pink
            MarkColor.Orange -> Res.string.redit_color_orange
        },
    )

@Composable
private fun styleName(style: MarkStyle): String =
    stringResource(
        when (style) {
            MarkStyle.Highlighter -> Res.string.redit_style_highlighter
            MarkStyle.Underline -> Res.string.redit_style_underline
            MarkStyle.WavyUnderline -> Res.string.redit_style_wavy
        },
    )

@Composable
private fun templateName(template: ExcerptTemplate): String =
    stringResource(
        when (template) {
            ExcerptTemplate.Plain -> Res.string.redit_share_template_plain
            ExcerptTemplate.Margin -> Res.string.redit_share_template_margin
            ExcerptTemplate.Folio -> Res.string.redit_share_template_folio
        },
    )

@Composable
private fun fontName(font: NovelFont): String =
    stringResource(
        when (font) {
            NovelFont.System -> Res.string.redit_font_system
            NovelFont.Serif -> Res.string.redit_font_serif
            NovelFont.LiterarySerif -> Res.string.redit_font_literary_serif
            NovelFont.CrimsonText -> Res.string.redit_font_crimson_text
            NovelFont.LibreBaskerville -> Res.string.redit_font_libre_baskerville
            NovelFont.AtkinsonHyperlegible -> Res.string.redit_font_atkinson_hyperlegible
            NovelFont.Lexend -> Res.string.redit_font_lexend
            NovelFont.Nunito -> Res.string.redit_font_nunito
            NovelFont.Monospaced -> Res.string.redit_font_monospaced
            NovelFont.DyslexiaFriendly -> Res.string.redit_font_dyslexia_friendly
            NovelFont.ComingSoon -> Res.string.redit_font_coming_soon
            NovelFont.PatrickHand -> Res.string.redit_font_patrick_hand
            NovelFont.ComicNeue -> Res.string.redit_font_comic_neue
            NovelFont.Kalam -> Res.string.redit_font_kalam
        },
    )

@Composable
private fun pageName(page: TextBackground): String =
    stringResource(
        when (page) {
            TextBackground.Paper -> Res.string.redit_page_paper
            TextBackground.White -> Res.string.redit_page_white
            TextBackground.Sepia -> Res.string.redit_page_sepia
            TextBackground.Dark -> Res.string.redit_page_dark
            TextBackground.Black -> Res.string.redit_page_black
            TextBackground.Harbor -> Res.string.redit_page_harbor
            TextBackground.Dawn -> Res.string.redit_page_dawn
            TextBackground.Dusk -> Res.string.redit_page_dusk
            TextBackground.Mint -> Res.string.redit_page_mint
            TextBackground.Lavender -> Res.string.redit_page_lavender
            TextBackground.Rose -> Res.string.redit_page_rose
            TextBackground.Gray -> Res.string.redit_page_gray
            TextBackground.Solarized -> Res.string.redit_page_solarized
            TextBackground.Slate -> Res.string.redit_page_slate
            TextBackground.Forest -> Res.string.redit_page_forest
            TextBackground.Amber -> Res.string.redit_page_amber
            TextBackground.SolarizedDark -> Res.string.redit_page_solarizeddark
        },
    )
