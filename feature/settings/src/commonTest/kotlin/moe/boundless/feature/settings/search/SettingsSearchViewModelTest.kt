package moe.boundless.feature.settings.search

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import moe.boundless.feature.settings.SettingsDestination
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsSearchViewModelTest {
    private fun make(
        store: ViewModelStore,
        platform: SettingsPlatform = SettingsPlatform.Android,
    ): SettingsSearchViewModel {
        val factory = viewModelFactory { addInitializer(SettingsSearchViewModel::class) { SettingsSearchViewModel(platform) } }
        return ViewModelProvider.create(store, factory)[SettingsSearchViewModel::class]
    }

    @Test
    fun `a fresh page has no query and no results`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val state = make(store).state.value
            assertEquals("", state.query)
            assertTrue(state.results.isEmpty())
            assertFalse(state.hasWords)
            store.clear()
        }

    @Test
    fun `typing finds results and a blank query clears them`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)

            vm.onEvent(SettingsSearchEvent.SetQuery("grayscale"))
            assertTrue(vm.state.value.hasWords)
            assertEquals(
                "Grayscale",
                vm.state.value.results
                    .first()
                    .label.text,
            )
            assertTrue(
                vm.state.value.results
                    .first()
                    .label.runs
                    .any { it.hit },
            )

            vm.onEvent(SettingsSearchEvent.SetQuery("   "))
            assertFalse(vm.state.value.hasWords)
            assertTrue(
                vm.state.value.results
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `a query nothing matches has words and no results`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)
            vm.onEvent(SettingsSearchEvent.SetQuery("zzzzqqq"))
            assertTrue(vm.state.value.hasWords)
            assertTrue(
                vm.state.value.results
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `clear empties the query`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)
            vm.onEvent(SettingsSearchEvent.SetQuery("backup"))
            vm.onEvent(SettingsSearchEvent.ClearQuery)
            assertEquals("", vm.state.value.query)
            assertTrue(
                vm.state.value.results
                    .isEmpty(),
            )
            store.clear()
        }

    @Test
    fun `tapping a result asks for its page once`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)
            vm.onEvent(SettingsSearchEvent.SetQuery("error log"))
            val row =
                vm.state.value.results
                    .first { it.label.text == "Error Log" }

            vm.onEvent(SettingsSearchEvent.Open(row.id))
            val request = assertNotNull(vm.state.value.navRequest)
            assertEquals(SettingsDestination.ErrorLog, request.destination)

            vm.onEvent(SettingsSearchEvent.NavHandled(request.id + 1))
            assertNotNull(vm.state.value.navRequest)
            vm.onEvent(SettingsSearchEvent.NavHandled(request.id))
            assertNull(vm.state.value.navRequest)
            store.clear()
        }

    @Test
    fun `opening twice makes two requests with different ids`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)
            vm.onEvent(SettingsSearchEvent.SetQuery("downloads"))
            val id =
                vm.state.value.results
                    .first()
                    .id
            vm.onEvent(SettingsSearchEvent.Open(id))
            val first = assertNotNull(vm.state.value.navRequest).id
            vm.onEvent(SettingsSearchEvent.Open(id))
            assertTrue(assertNotNull(vm.state.value.navRequest).id > first)
            store.clear()
        }

    @Test
    fun `an unknown result id opens nothing`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val vm = make(store)
            vm.onEvent(SettingsSearchEvent.Open(-1))
            vm.onEvent(SettingsSearchEvent.Open(100_000))
            assertNull(vm.state.value.navRequest)
            store.clear()
        }

    @Test
    fun `Apple does not find an Android only setting`() =
        runSettingsScreenTest {
            val store = ViewModelStore()
            val android = make(store, SettingsPlatform.Android)
            val apple = make(ViewModelStore(), SettingsPlatform.Apple)
            android.onEvent(SettingsSearchEvent.SetQuery("volume keys"))
            apple.onEvent(SettingsSearchEvent.SetQuery("volume keys"))
            assertTrue(
                android.state.value.results
                    .any { it.label.text == "Volume Keys" },
            )
            assertTrue(
                apple.state.value.results
                    .none { it.label.text == "Volume Keys" },
            )
            store.clear()
        }
}
