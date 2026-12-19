package moe.boundless.desktop.ui.tabs

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.desktop.ui.shot
import moe.boundless.feature.library.migration.MigrationSetupEvent
import moe.boundless.feature.library.migration.MigrationSetupUiState
import moe.boundless.feature.library.migration.MigrationTarget
import moe.boundless.ui.app.library.MigrationTargetSheet
import moe.boundless.ui.app.library.MigrationTargetTags
import moe.boundless.ui.mint.MintTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** The shared Mint "Migrate to" sheet: what it draws for each state, and the one event each touch sends. */
@OptIn(ExperimentalTestApi::class)
class MintMigrationSheetTest {
    private val phone = Size(402f, 760f)
    private val events = mutableListOf<MigrationSetupEvent>()
    private val picked = mutableListOf<String>()
    private var dismissed = 0

    private val loaded =
        MigrationSetupUiState(
            titleCount = 4,
            isLoaded = true,
            options = MigrationOptions(deepSearch = false, carryHistory = true),
            targets =
                listOf(
                    MigrationTarget("hub", "Anime Hub", suggested = true),
                    MigrationTarget("kai", "Anime Kai", suggested = false),
                    MigrationTarget("sora", "Sora Streams", suggested = false),
                ),
        )

    private fun ComposeUiTest.show(state: MigrationSetupUiState) {
        setContent {
            MintTheme {
                MigrationTargetSheet(
                    state = state,
                    onEvent = { events += it },
                    onPick = { picked += it },
                    onDismiss = { dismissed++ },
                    animate = false,
                )
            }
        }
        waitForIdle()
    }

    @Test
    fun `the sheet with sources`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            shot("mint-migrate")
        }

    @Test
    fun `the sheet for one title with no source to go to`() =
        runSkikoComposeUiTest(phone) {
            show(MigrationSetupUiState(titleCount = 1, isLoaded = true))
            onNodeWithTag(MigrationTargetTags.EMPTY).assertExists()
            shot("mint-migrate-none")
        }

    @Test
    fun `the sheet while it loads`() =
        runSkikoComposeUiTest(phone) {
            show(MigrationSetupUiState(titleCount = 2))
            onNodeWithTag(MigrationTargetTags.LOADING).assertExists()
            shot("mint-migrate-loading")
        }

    @Test
    fun `a tap on a source picks it`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            onNodeWithTag(MigrationTargetTags.target("kai")).performClick()
            assertEquals(listOf("kai"), picked)
        }

    @Test
    fun `each option sends its own event`() =
        runSkikoComposeUiTest(phone) {
            show(loaded)
            onNodeWithTag(MigrationTargetTags.DEEP_SEARCH).performClick()
            onNodeWithTag(MigrationTargetTags.CARRY_PROGRESS).performClick()
            onNodeWithTag(MigrationTargetTags.CARRY_HISTORY).performClick()
            onNodeWithTag(MigrationTargetTags.CARRY_TRACKERS).performClick()
            onNodeWithTag(MigrationTargetTags.CARRY_COVER).performClick()
            assertEquals(
                listOf(
                    MigrationSetupEvent.SetDeepSearch(true),
                    MigrationSetupEvent.SetCarryReadProgress(false),
                    MigrationSetupEvent.SetCarryHistory(false),
                    MigrationSetupEvent.SetCarryTrackerLinks(false),
                    MigrationSetupEvent.SetCarryCustomCover(false),
                ),
                events,
            )
        }
}
