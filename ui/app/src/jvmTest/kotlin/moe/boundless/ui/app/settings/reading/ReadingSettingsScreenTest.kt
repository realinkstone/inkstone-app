package moe.boundless.ui.app.settings.reading

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import moe.boundless.core.model.reader.NovelPreset
import moe.boundless.core.model.reader.ReaderFloatingButton
import moe.boundless.core.model.reader.ReaderTapGrid
import moe.boundless.core.model.reader.TapGridAction
import moe.boundless.core.model.reader.TapGridArea
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsUiState
import moe.boundless.feature.reader.settings.SettingOption
import moe.boundless.feature.reader.settings.SettingRow
import moe.boundless.feature.reader.settings.SettingsSection
import moe.boundless.feature.reader.settings.TextReplaceSummary
import moe.boundless.ui.app.settings.Sent
import moe.boundless.ui.app.settings.assertSent
import moe.boundless.ui.app.settings.mint
import moe.boundless.ui.app.settings.tap
import moe.boundless.ui.app.settings.tapBack
import moe.boundless.ui.app.settings.word
import moe.boundless.ui.app.settings.wordAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ReadingSettingsScreenTest {
    private fun state(
        kind: ReadingSettingsKind,
        vararg sections: SettingsSection,
        count: Int = 0,
        replace: TextReplaceSummary? = null,
    ) = ReadingSettingsUiState(kind = kind, isLoaded = true, sections = sections.toList(), titleFilterCount = count, textReplace = replace)

    private val display =
        SettingsSection(
            "display",
            listOf(
                SettingRow.Toggle("fullScreen", value = false),
                SettingRow.Slider("brightness", value = 40.0, min = 0.0, max = 100.0, step = 5.0),
                SettingRow.Choice("readingMode", listOf("pagedLtr", "pagedRtl", "longStrip").map(::SettingOption), "pagedLtr"),
            ),
        )

    private val comics = state(ReadingSettingsKind.Comics, display)

    private fun androidx.compose.ui.test.ComposeUiTest.show(
        comics: ReadingSettingsUiState = this@ReadingSettingsScreenTest.comics,
        general: ReadingSettingsUiState =
            state(ReadingSettingsKind.General, SettingsSection("display", listOf(SettingRow.Toggle("fullScreen", true)))),
        novels: ReadingSettingsUiState = state(ReadingSettingsKind.Novels, display),
        initial: ReadingSettingsKind = ReadingSettingsKind.Comics,
        sent: Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>> = Sent(),
        onManage: () -> Unit = {},
        onBack: (() -> Unit)? = {},
    ) = mint { ReadingSettingsScreen(general, comics, novels, initial, { k, e -> sent.send(k to e) }, onBack, onManage, animate = false) }

    @Test
    fun `a page still loading shows the kinds and no rows`() =
        runComposeUiTest {
            show(comics = ReadingSettingsUiState(kind = ReadingSettingsKind.Comics))
            onNodeWithTag(ReadingSettingsTags.SCREEN).assertIsDisplayed()
            for (kind in ReadingSettingsKind.entries) onNodeWithTag(ReadingSettingsTags.kind(kind)).assertExists()
            word("Display").assertDoesNotExist()
        }

    @Test
    fun `the page opens on the kind it is given`() =
        runComposeUiTest {
            show(initial = ReadingSettingsKind.General)
            onNodeWithTag(ReadingSettingsTags.kind(ReadingSettingsKind.General)).assertIsSelected()
            onNodeWithTag(ReadingSettingsTags.row("fullScreen")).assertExists()
        }

    @Test
    fun `choosing a kind swaps the rows and tags events with that kind`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(sent = sent)
            onNodeWithTag(ReadingSettingsTags.kind(ReadingSettingsKind.Novels)).performClick()
            onNodeWithTag(ReadingSettingsTags.kind(ReadingSettingsKind.Novels)).assertIsSelected()
            onNodeWithTag(ReadingSettingsTags.row("fullScreen")).performScrollTo().performClick()
            assertSent(listOf(ReadingSettingsKind.Novels to ReadingSettingsEvent.SetToggle("fullScreen", true)), sent.all)
        }

    @Test
    fun `rows are drawn with their words and a toggle sends its flip`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(sent = sent)
            word("Display").assertExists()
            word("Full Screen").assertExists()
            word("The system bars hide while you read.").assertExists()
            word("40%").assertExists()
            word("Brightness").assertExists()
            onNodeWithTag(ReadingSettingsTags.row("fullScreen")).performClick()
            assertSent(listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.SetToggle("fullScreen", true)), sent.all)
        }

    @Test
    fun `a disabled toggle sends nothing`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val off =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection("display", listOf(SettingRow.Toggle("fullScreen", false, enabled = false))),
                )
            show(comics = off, sent = sent)
            onNodeWithTag(ReadingSettingsTags.row("fullScreen")).performClick()
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `a short choice lists its options inline and sends the pick`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(sent = sent)
            word("Paged (Left to Right)").assertIsSelected()
            tap("Long Strip")
            assertSent(listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.SetChoice("readingMode", "longStrip")), sent.all)
        }

    @Test
    fun `a long choice opens a sheet to pick from`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val many =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection(
                        "display",
                        listOf(SettingRow.Choice("readingMode", listOf("a", "b", "c", "d", "e").map(::SettingOption), "a")),
                    ),
                )
            show(comics = many, sent = sent)
            word("Reading Mode").performScrollTo()
            word("a").performClick()
            word("e").performClick()
            assertSent(listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.SetChoice("readingMode", "e")), sent.all)
        }

    @Test
    fun `a destructive action asks first and then runs`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val withAction =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection("actions", listOf(SettingRow.Action("clearTitleFilters", destructive = true))),
                    count = 3,
                )
            show(comics = withAction, sent = sent)
            word("3 titles have a color filter of their own.").assertExists()
            word("Clear All Title Filters").performClick()
            word("Clear All Title Filters?").assertExists()
            assertTrue(sent.all.isEmpty())
            word("Clear").performClick()
            assertSent(listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.Run("clearTitleFilters")), sent.all)
        }

    @Test
    fun `cancelling a destructive action runs nothing`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val withAction =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection("actions", listOf(SettingRow.Action("clearTitleFilters", destructive = true))),
                )
            show(comics = withAction, sent = sent)
            word("Clear All Title Filters").performClick()
            word("Cancel").performClick()
            assertTrue(sent.all.isEmpty())
        }

    @Test
    fun `one title is counted in the singular`() =
        runComposeUiTest {
            val withAction =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection("actions", listOf(SettingRow.Action("clearTitleFilters", destructive = true))),
                    count = 1,
                )
            show(comics = withAction)
            word("1 title has a color filter of its own.").assertExists()
        }

    @Test
    fun `a plain action runs at once`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val withAction = state(ReadingSettingsKind.Comics, SettingsSection("actions", listOf(SettingRow.Action("doThing"))))
            show(comics = withAction, sent = sent)
            onNodeWithTag(ReadingSettingsTags.row("doThing")).performScrollTo().performClick()
            assertSent(listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.Run("doThing")), sent.all)
        }

    private val tapGrid =
        state(
            ReadingSettingsKind.Comics,
            SettingsSection("controls", listOf(SettingRow.TapGrid("tapGrid", ReaderTapGrid.Cleared, custom = true))),
        )

    @Test
    fun `a tap cell opens its sheet and a pick sends the cell for a comic with its long tap kept`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(comics = tapGrid, sent = sent)
            word("Customize Tap Grid").performClick()
            onNodeWithTag("reading_grid_${TapGridArea.TopLeft.name}").performClick()
            wordAt("Next Page", 0).performClick()
            assertSent(
                listOf(
                    ReadingSettingsKind.Comics to
                        ReadingSettingsEvent.SetTapGridCell(TapGridArea.TopLeft, TapGridAction.NextPage, TapGridAction.None),
                ),
                sent.all,
            )
        }

    @Test
    fun `clear all sends clear and reset asks first`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(comics = tapGrid, sent = sent)
            word("Customize Tap Grid").performClick()
            onNodeWithTag("reading_grid_clear").performClick()
            onNodeWithTag("reading_grid_reset").performClick()
            word("Reset to Defaults?").assertExists()
            word("Reset").performClick()
            assertSent(
                listOf(
                    ReadingSettingsKind.Comics to ReadingSettingsEvent.ClearTapGrid,
                    ReadingSettingsKind.Comics to ReadingSettingsEvent.ResetTapGrid,
                ),
                sent.all,
            )
        }

    @Test
    fun `presets in the tap grid are for a custom novel grid only`() =
        runComposeUiTest {
            val novelGrid =
                state(
                    ReadingSettingsKind.Novels,
                    SettingsSection("controls", listOf(SettingRow.TapGrid("tapGrid", ReaderTapGrid.Cleared, custom = true))),
                )
            show(novels = novelGrid, initial = ReadingSettingsKind.Novels)
            word("Customize Tap Grid").performClick()
            onNodeWithTag("reading_grid_presets").assertExists()
        }

    @Test
    fun `a comic tap grid has no preset button`() =
        runComposeUiTest {
            show(comics = tapGrid)
            word("Customize Tap Grid").performClick()
            onNodeWithTag("reading_grid_presets").assertDoesNotExist()
        }

    private val floating =
        state(
            ReadingSettingsKind.Comics,
            SettingsSection(
                "controls",
                listOf(SettingRow.FloatingButtons("floatingButtons", listOf(ReaderFloatingButton.AutoScroll), max = 4)),
            ),
        )

    @Test
    fun `floating buttons list the picks and toggle one in the sheet`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            show(comics = floating, sent = sent)
            word("Auto Scroll").assertExists()
            word("Floating Buttons").performClick()
            onNodeWithTag("reading_floating_SharePage").performClick()
            assertSent(
                listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.SharePage)),
                sent.all,
            )
        }

    @Test
    fun `a full set of floating buttons ignores one more`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            val full =
                state(
                    ReadingSettingsKind.Comics,
                    SettingsSection(
                        "controls",
                        listOf(SettingRow.FloatingButtons("floatingButtons", ReaderFloatingButton.entries.take(2), max = 2)),
                    ),
                )
            show(comics = full, sent = sent)
            word("Floating Buttons").performClick()
            word("Four buttons is the most. Pick one again to remove it.").assertExists()
            onNodeWithTag("reading_floating_${ReaderFloatingButton.entries[3].name}").performClick()
            assertTrue(sent.all.isEmpty())
            onNodeWithTag("reading_floating_${ReaderFloatingButton.entries[0].name}").performClick()
            assertSent(
                listOf(ReadingSettingsKind.Comics to ReadingSettingsEvent.ToggleFloatingButton(ReaderFloatingButton.entries[0])),
                sent.all,
            )
        }

    @Test
    fun `novels offer their looks and text replacement`() =
        runComposeUiTest {
            val sent = Sent<Pair<ReadingSettingsKind, ReadingSettingsEvent>>()
            var manage = 0
            val novels = state(ReadingSettingsKind.Novels, display, replace = TextReplaceSummary(total = 3, on = 2))
            show(novels = novels, initial = ReadingSettingsKind.Novels, sent = sent, onManage = { manage++ })
            onNodeWithTag("reading_preset_${NovelPreset.Classic.name}").performClick()
            word("2 of 3 rules are on.").performScrollTo().assertExists()
            onNodeWithTag("reading_text_replace").performClick()
            assertSent(listOf(ReadingSettingsKind.Novels to ReadingSettingsEvent.ApplyNovelPreset(NovelPreset.Classic)), sent.all)
            assertEquals(1, manage)
        }

    @Test
    fun `no text replace rules says so and comics have no such row`() =
        runComposeUiTest {
            show(novels = state(ReadingSettingsKind.Novels, display), initial = ReadingSettingsKind.Novels)
            word("Find and replace text in novels as you read.").performScrollTo().assertExists()
        }

    @Test
    fun `comics have no looks or text replacement`() =
        runComposeUiTest {
            show()
            onNodeWithTag("reading_text_replace").assertDoesNotExist()
            onNodeWithTag("reading_preset_${NovelPreset.Classic.name}").assertDoesNotExist()
        }

    @Test
    fun `back calls back`() =
        runComposeUiTest {
            var backs = 0
            show(onBack = { backs++ })
            tapBack()
            assertEquals(1, backs)
        }
}
