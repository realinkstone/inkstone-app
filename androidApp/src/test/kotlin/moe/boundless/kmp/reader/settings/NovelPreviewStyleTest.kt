package moe.boundless.kmp.reader.settings

import moe.boundless.core.model.reader.NovelFont
import moe.boundless.core.model.reader.NovelPreset
import moe.boundless.core.model.reader.TextBackground
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingsSection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NovelPreviewStyleTest {
    private fun choice(
        id: String,
        selected: String,
    ): SettingRow = SettingRow.Choice(id, listOf(SettingOption(selected)), selected)

    private fun slider(
        id: String,
        value: Double,
    ): SettingRow = SettingRow.Slider(id, value, 0.0, 200.0, 1.0)

    private fun state(
        font: String = "system",
        page: String = "paper",
        size: Double = 100.0,
        dark: String = "dark",
        auto: Boolean = false,
        dimmer: Boolean = false,
    ) = ReadingSettingsUiState(
        kind = ReadingSettingsKind.Novels,
        sections =
            listOf(
                SettingsSection(
                    "typography",
                    listOf(
                        choice("font", font),
                        slider("fontSize", size),
                        slider("lineSpacing", 1.4),
                        SettingRow.Toggle("justify", true),
                        SettingRow.Toggle("firstLineIndent", true),
                    ),
                ),
                SettingsSection(
                    "background",
                    listOf(
                        choice("textBackground", page),
                        SettingRow.Toggle("autoDarkPage", auto),
                        choice("darkPage", dark),
                        SettingRow.Toggle("dimmerEnabled", dimmer),
                        slider("dimmerOpacity", 50.0),
                    ),
                ),
            ),
        isLoaded = true,
    )

    @Test
    fun `the preview reads the rows of the page`() {
        val style = NovelPreviewStyle.of(state(font = "literarySerif", page = "mint", size = 120.0), showsDark = false)

        assertEquals(NovelFont.LiterarySerif, style.font)
        assertEquals(TextBackground.Mint, style.page)
        assertEquals(120.0, style.fontSize)
        assertEquals(1.4, style.lineSpacing)
        assertTrue(style.justify)
        assertTrue(style.firstLineIndent)
    }

    @Test
    fun `the size is the body size times the percent and the faces own scale`() {
        val style = NovelPreviewStyle.of(state(font = "literarySerif", size = 125.0), showsDark = false)

        assertEquals(16.0 * 1.25 * NovelFont.LiterarySerif.sizeScale, style.points, 0.001)
    }

    @Test
    fun `the dark page shows while the app is dark and auto dark page is on`() {
        val auto = state(page = "paper", dark = "black", auto = true)

        assertEquals(TextBackground.Black, NovelPreviewStyle.of(auto, showsDark = true).page)
        assertEquals(TextBackground.Paper, NovelPreviewStyle.of(auto, showsDark = false).page)
        assertEquals(TextBackground.Paper, NovelPreviewStyle.of(state(page = "paper", dark = "black"), showsDark = true).page)
    }

    @Test
    fun `a large window and the width size the preview as they do the reader`() {
        val tablet = NovelPreviewStyle.of(state(size = 100.0), showsDark = false, largeWindow = true)
        assertEquals(18.0, tablet.points, 0.001)
        assertEquals(24.0, NovelPreviewStyle.of(state(), showsDark = false).side(400.0))
        assertEquals(150.0, tablet.side(1000.0))
        assertEquals(24.0, tablet.side(600.0))
    }

    @Test
    fun `both pages can be looked at while auto dark page is on and a look is recognised by the page chosen`() {
        val auto = state(page = "mint", dark = "black", auto = true)
        val light = NovelPreviewStyle.of(auto, showsDark = false)
        val dark = NovelPreviewStyle.of(auto, showsDark = true)

        assertEquals(TextBackground.Mint, light.page)
        assertEquals(TextBackground.Black, dark.page)
        assertTrue(light.autoDark)
        assertEquals(light.lightPage, dark.lightPage)
    }

    @Test
    fun `without auto dark page the card always shows the page chosen`() {
        val off = state(page = "mint", dark = "black", auto = false)

        assertEquals(TextBackground.Mint, NovelPreviewStyle.of(off, showsDark = true).page)
    }

    @Test
    fun `the sample has no heading because the reader has none`() {
        assertEquals(2, NovelPreviewStyle.SAMPLE.size)
        assertTrue(NovelPreviewStyle.SAMPLE.all { it.endsWith(".") })
    }

    @Test
    fun `the dimmer only counts while it is on`() {
        assertEquals(0.0, NovelPreviewStyle.of(state(dimmer = false), showsDark = false).dim)
        assertEquals(0.5, NovelPreviewStyle.of(state(dimmer = true), showsDark = false).dim, 0.001)
    }

    @Test
    fun `the sample indents each paragraph when the reader does`() {
        val style = NovelPreviewStyle.of(state(), showsDark = false)

        assertTrue(style.paragraphs.all { it.startsWith(NovelPreviewStyle.INDENT) })
        assertEquals(NovelPreviewStyle.SAMPLE.size, style.paragraphs.size)
    }

    @Test
    fun `a look is recognised on the style it was applied to and no other`() {
        for (preset in NovelPreset.entries) {
            val style =
                NovelPreviewStyle(
                    font = preset.font,
                    fontSize = preset.fontSize,
                    lineSpacing = preset.lineSpacing,
                    paragraphSpacing = preset.paragraphSpacing,
                    margins = preset.margins,
                    justify = preset.justify,
                    firstLineIndent = preset.firstLineIndent,
                    lightPage = preset.page,
                )
            assertTrue(style.matches(preset), preset.name)
            for (other in NovelPreset.entries.filter { it != preset }) assertFalse(style.matches(other), "${other.name} on ${preset.name}")
        }
    }
}
