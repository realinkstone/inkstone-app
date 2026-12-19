package moe.boundless.feature.settings.textreplace

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.reader.replace.TextReplaceDocument
import moe.boundless.core.model.reader.replace.TextReplaceRule
import moe.boundless.core.preferences.reader.TextReplaceJson
import moe.boundless.core.preferences.reader.TextReplaceRules
import moe.boundless.core.preferences.reader.TextReplaceRunner
import moe.boundless.data.testing.FakeInstalledSourceRepository
import moe.boundless.data.testing.TestDispatcherProvider
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private class FakeRules(
    initial: TextReplaceDocument = TextReplaceDocument(),
) : TextReplaceRules {
    val current = MutableStateFlow(initial)
    override val document: Flow<TextReplaceDocument> = current

    override suspend fun update(change: (TextReplaceDocument) -> TextReplaceDocument) {
        current.value = change(current.value)
    }
}

private class FixedClock(
    private val at: Instant,
) : Clock {
    override fun now(): Instant = at
}

private val Noon = Instant.parse("2026-10-27T12:00:00Z")

@OptIn(ExperimentalCoroutinesApi::class)
class TextReplaceViewModelTest {
    private fun rule(
        id: String,
        pattern: String = id,
        replacement: String = "",
        group: String = "",
    ) = TextReplaceRule(id = id, pattern = pattern, replacement = replacement, group = group)

    private fun documentOf(vararg rules: TextReplaceRule): TextReplaceDocument =
        rules.fold(TextReplaceDocument()) { document, rule -> checkNotNull(document.add(rule, now = 1)) }

    private fun make(
        rules: FakeRules,
        store: ViewModelStore,
        dispatcher: TestDispatcher,
        sources: FakeInstalledSourceRepository = FakeInstalledSourceRepository(),
    ): TextReplaceViewModel {
        val clock = FixedClock(Noon)
        val runner = TextReplaceRunner(rules, TestDispatcherProvider(dispatcher), clock)
        val factory =
            viewModelFactory { addInitializer(TextReplaceViewModel::class) { TextReplaceViewModel(rules, runner, sources, clock) } }
        return ViewModelProvider.create(store, factory)[TextReplaceViewModel::class]
    }

    @Test
    fun `the rules are shown in run order under their groups`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a"), rule("b", group = "Ads"), rule("c")))
            val vm = make(rules, ViewModelStore(), dispatcher)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertEquals(listOf("", "Ads"), state.groups.map { it.name })
            assertEquals(
                listOf("a", "c"),
                state.groups
                    .first()
                    .rules
                    .map { it.id },
            )
            assertEquals(3, state.total)
            assertEquals(3, state.on)
        }

    @Test
    fun `the sources start with Local Files and then the installed ones`() =
        runSettingsScreenTest { dispatcher ->
            val vm = make(FakeRules(), ViewModelStore(), dispatcher, FakeInstalledSourceRepository(listOf(testInstalled("one"))))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(
                listOf("local", "one"),
                vm.state.value.sources
                    .map { it.id },
            )
            assertEquals(
                "Local Files",
                vm.state.value.sources
                    .first()
                    .name,
            )
        }

    @Test
    fun `a new rule is added with an id of its own at the end`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a")))
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Save(rule(id = "", pattern = "new", replacement = "n")))
            dispatcher.scheduler.advanceUntilIdle()

            val added =
                rules.current.value.ordered
                    .last()
            assertEquals("new", added.pattern)
            assertTrue(added.id.isNotEmpty())
            assertEquals(Noon.toEpochMilliseconds(), added.updatedAt)
        }

    @Test
    fun `saving a known rule edits it and keeps its place`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a"), rule("b")))
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Save(rule("a", pattern = "edited").copy(order = 99)))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(
                listOf("a", "b"),
                rules.current.value.ordered
                    .map { it.id },
            )
            assertEquals(
                "edited",
                rules.current.value
                    .ruleById("a")!!
                    .pattern,
            )
            assertEquals(
                0,
                rules.current.value
                    .ruleById("a")!!
                    .order,
            )
        }

    @Test
    fun `a full list says so and keeps its rules`() =
        runSettingsScreenTest { dispatcher ->
            var document = TextReplaceDocument()
            repeat(TextReplaceRule.RULES_LIMIT) { document = checkNotNull(document.add(rule("r$it"), now = 1)) }
            val rules = FakeRules(document)
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Save(rule(id = "", pattern = "one more")))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(TextReplaceRule.RULES_LIMIT, rules.current.value.rules.size)
            assertTrue(
                vm.state.value.message!!
                    .isError,
            )
        }

    @Test
    fun `switches and moves go to the document`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a"), rule("b"), rule("c")))
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.SetEnabled("a", false))
            vm.onEvent(TextReplaceEvent.Move("c", earlier = true))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                false,
                rules.current.value
                    .ruleById("a")!!
                    .enabled,
            )
            assertEquals(
                listOf("a", "c", "b"),
                rules.current.value.ordered
                    .map { it.id },
            )
            assertEquals(2, vm.state.value.on)

            vm.onEvent(TextReplaceEvent.Move("a", earlier = false))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                listOf("c", "a", "b"),
                rules.current.value.ordered
                    .map { it.id },
            )

            vm.onEvent(TextReplaceEvent.EnableAll)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(
                rules.current.value.rules
                    .all { it.enabled },
            )
            vm.onEvent(TextReplaceEvent.DisableAll)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(
                rules.current.value.rules
                    .none { it.enabled },
            )
        }

    @Test
    fun `deleting one rule or all remembers the deletion`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a"), rule("b")))
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Delete("a"))
            dispatcher.scheduler.advanceUntilIdle()
            assertNull(rules.current.value.ruleById("a"))
            assertTrue("a" in rules.current.value.removed)

            vm.onEvent(TextReplaceEvent.DeleteAll)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(emptyList(), rules.current.value.rules)
            assertTrue("b" in rules.current.value.removed)
        }

    @Test
    fun `the preview waits for typing to stop and shows what the rule does`() =
        runSettingsScreenTest { dispatcher ->
            val vm = make(FakeRules(), ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Preview(rule("p", "site\\.example", "[site]"), "Visit site.example now"))
            dispatcher.scheduler.advanceTimeBy(100)
            assertFalse(vm.state.value.preview.ready)

            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.preview.ready)
            assertEquals("Visit [site] now", vm.state.value.preview.text)
        }

    @Test
    fun `a rule that cannot be saved previews as the sample`() =
        runSettingsScreenTest { dispatcher ->
            val vm = make(FakeRules(), ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Preview(rule("p", "(broken", "x"), "Sample"))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals("Sample", vm.state.value.preview.text)
        }

    @Test
    fun `an export carries the rules in run order and is released when handled`() =
        runSettingsScreenTest { dispatcher ->
            val vm = make(FakeRules(documentOf(rule("a", "x"), rule("b", "y"))), ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Export)
            dispatcher.scheduler.advanceUntilIdle()
            val export = assertNotNull(vm.state.value.file)
            assertEquals("boundless-text-replace-rules.json", export.fileName)
            assertEquals(listOf("a", "b"), TextReplaceJson.parseExport(export.text)!!.rules.map { it.id })

            vm.onEvent(TextReplaceEvent.ExportHandled(export.id, succeeded = true))
            assertNull(vm.state.value.file)
            assertNull(vm.state.value.message)

            vm.onEvent(TextReplaceEvent.Export)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(
                TextReplaceEvent.ExportHandled(
                    vm.state.value.file!!
                        .id,
                    succeeded = false,
                ),
            )
            assertEquals(
                "Could not export the rules.",
                vm.state.value.message!!
                    .text,
            )
        }

    @Test
    fun `nothing to export says so`() =
        runSettingsScreenTest { dispatcher ->
            val vm = make(FakeRules(), ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Export)
            dispatcher.scheduler.advanceUntilIdle()

            assertNull(vm.state.value.file)
            assertEquals(
                "There are no rules to export.",
                vm.state.value.message!!
                    .text,
            )
        }

    @Test
    fun `an import adds the rules and skips what is here and counts what is not valid`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules(documentOf(rule("a", "same")))
            val vm = make(rules, ViewModelStore(), dispatcher)
            val file =
                """{"format":"boundless-text-replace-rules","version":1,"rules":""" +
                    """[{"id":"x","pattern":"same"},{"id":"y","pattern":"fresh"},{"id":"z","pattern":"(bad"}]}"""

            vm.onEvent(TextReplaceEvent.Import(file))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(
                listOf("same", "fresh"),
                rules.current.value.ordered
                    .map { it.pattern },
            )
            assertEquals(
                "Imported 1 rule (1 already here, 1 not valid).",
                vm.state.value.message!!
                    .text,
            )
        }

    @Test
    fun `a file that is not a rules file is refused`() =
        runSettingsScreenTest { dispatcher ->
            val rules = FakeRules()
            val vm = make(rules, ViewModelStore(), dispatcher)

            vm.onEvent(TextReplaceEvent.Import("""{"hello":1}"""))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(emptyList(), rules.current.value.rules)
            assertTrue(
                vm.state.value.message!!
                    .isError,
            )
        }
}
