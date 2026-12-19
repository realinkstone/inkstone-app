package moe.boundless.feature.settings.storage

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.model.ReadingCacheLimit
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.data.sources.runtime.ChapterContentStore
import moe.boundless.data.testing.FakeAppearancePreferences
import moe.boundless.data.testing.FakeCatalogCrawl
import moe.boundless.data.testing.FakeCatalogStore
import moe.boundless.data.testing.testManga
import moe.boundless.feature.settings.runSettingsScreenTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeProbe(
    var images: Long = 0,
    var other: Long = 0,
    var failMeasure: Boolean = false,
    var failClear: Boolean = false,
) : StorageProbe {
    var cleared = 0

    override suspend fun readingCacheBytes(): Long = if (failMeasure) error("no disk") else images

    override suspend fun otherBytes(): Long = other

    override suspend fun clearReadingCache() {
        if (failClear) error("busy")
        cleared++
        images = 0
    }
}

private class FakeLimits(
    initial: ReadingCacheLimit = ReadingCacheLimit.Default,
) : ReadingCachePreferences {
    val value = MutableStateFlow(initial)
    override val limit = value

    override suspend fun setLimit(limit: ReadingCacheLimit) {
        value.value = limit
    }

    override suspend fun current(): ReadingCacheLimit = value.first()
}

class StorageViewModelTest {
    private fun make(
        store: ViewModelStore,
        probe: FakeProbe = FakeProbe(),
        limits: FakeLimits = FakeLimits(),
        downloaded: Long = 0,
        imported: Long = 0,
        chapters: ChapterContentStore? = null,
        appearance: FakeAppearancePreferences? = null,
        catalogue: FakeCatalogStore? = null,
        crawl: FakeCatalogCrawl? = null,
    ): StorageViewModel {
        val factory =
            viewModelFactory {
                addInitializer(StorageViewModel::class) {
                    StorageViewModel({ downloaded }, { imported }, probe, limits, chapters, catalogue, appearance, crawl)
                }
            }
        return ViewModelProvider.create(store, factory)[StorageViewModel::class]
    }

    @Test
    fun `the buckets with something in them are listed largest first with a total`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeProbe(images = 500, other = 20), downloaded = 100, imported = 0)
            dispatcher.scheduler.advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.isLoaded)
            assertEquals(listOf(StorageBucket.Images, StorageBucket.Downloads, StorageBucket.Other), state.rows.map { it.bucket })
            assertEquals(listOf(500L, 100L, 20L), state.rows.map { it.bytes })
            assertEquals(620L, state.totalBytes)
            assertEquals(500L, state.readingCacheBytes)
            store.clear()
        }

    @Test
    fun `Build Whole Catalogue is on until the reader turns it off`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val appearance = FakeAppearancePreferences()
            val vm = make(store, appearance = appearance)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.buildWholeCatalogue)

            vm.onEvent(StorageEvent.SetBuildWholeCatalogue(false))
            dispatcher.scheduler.advanceUntilIdle()

            assertFalse(vm.state.value.buildWholeCatalogue)
            assertFalse(appearance.current.buildWholeCatalogue)
            store.clear()
        }

    @Test
    fun `clearing the merged catalogue makes the crawl begin again`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val catalogue = FakeCatalogStore()
            catalogue.record("a", listOf(testManga("1", "Alpha Title")), SourceMedium.Comics)
            val crawl = FakeCatalogCrawl()
            val vm = make(store, catalogue = catalogue, crawl = crawl)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(StorageEvent.ClearCatalogue)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(0, catalogue.size())
            assertEquals(1, crawl.restarts)
            store.clear()
        }

    private class FakeChapters(
        var held: Long,
    ) : ChapterContentStore {
        var cleared = 0

        override suspend fun bytes(): Long = held

        override suspend fun clear() {
            cleared++
            held = 0
        }
    }

    @Test
    fun `the kept chapters are a bucket of their own`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeProbe(images = 500), chapters = FakeChapters(50))
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(
                listOf(StorageBucket.Images, StorageBucket.Chapters),
                vm.state.value.rows
                    .map { it.bucket },
            )
            assertEquals(550L, vm.state.value.totalBytes)
            store.clear()
        }

    @Test
    fun `clearing the reading cache empties the kept chapters too`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val chapters = FakeChapters(50)
            val vm = make(store, FakeProbe(images = 500), chapters = chapters)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(StorageEvent.ClearReadingCache)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, chapters.cleared)
            assertTrue(
                vm.state.value.rows
                    .none { it.bucket == StorageBucket.Chapters },
            )
            store.clear()
        }

    @Test
    fun `nothing kept means no rows`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store)
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.isLoaded)
            assertTrue(
                vm.state.value.rows
                    .isEmpty(),
            )
            assertEquals(0L, vm.state.value.totalBytes)
            store.clear()
        }

    @Test
    fun `a measure that fails counts as nothing instead of failing the page`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeProbe(images = 5, other = 7, failMeasure = true))
            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(vm.state.value.isLoaded)
            assertEquals(
                listOf(StorageBucket.Other),
                vm.state.value.rows
                    .map { it.bucket },
            )
            store.clear()
        }

    @Test
    fun `the limit shows the stored choice and picking one writes it`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val limits = FakeLimits(ReadingCacheLimit.Mb500)
            val vm = make(store, limits = limits)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ReadingCacheLimit.Mb500, vm.state.value.limit)

            vm.onEvent(StorageEvent.SetLimit(ReadingCacheLimit.Unrestricted))
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ReadingCacheLimit.Unrestricted, limits.value.value)
            assertEquals(ReadingCacheLimit.Unrestricted, vm.state.value.limit)
            assertEquals(ReadingCacheLimit.entries, vm.state.value.limits)
            store.clear()
        }

    @Test
    fun `clearing empties the picture caches says so and measures again`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val probe = FakeProbe(images = 900, other = 10)
            val vm = make(store, probe)
            dispatcher.scheduler.advanceUntilIdle()

            vm.onEvent(StorageEvent.ClearReadingCache)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, probe.cleared)
            val state = vm.state.value
            assertFalse(state.isClearing)
            assertEquals(0L, state.readingCacheBytes)
            val message = assertNotNull(state.message)
            assertEquals("Reading cache cleared.", message.text)
            vm.onEvent(StorageEvent.MessageShown(message.id))
            assertNull(vm.state.value.message)
            store.clear()
        }

    @Test
    fun `the kept chapters are cleared even when the picture cache clear fails`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val chapters = FakeChapters(50)
            val vm = make(store, FakeProbe(images = 900, failClear = true), chapters = chapters)
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(StorageEvent.ClearReadingCache)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, chapters.cleared)
            assertEquals(
                "The reading cache could not be cleared.",
                vm.state.value.message
                    ?.text,
            )
            store.clear()
        }

    @Test
    fun `a clear that fails says so`() =
        runSettingsScreenTest { dispatcher ->
            val store = ViewModelStore()
            val vm = make(store, FakeProbe(images = 900, failClear = true))
            dispatcher.scheduler.advanceUntilIdle()
            vm.onEvent(StorageEvent.ClearReadingCache)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(
                "The reading cache could not be cleared.",
                vm.state.value.message
                    ?.text,
            )
            assertEquals(900L, vm.state.value.readingCacheBytes)
            store.clear()
        }

    @Test
    fun `the limit figures are the ones Flutter has`() {
        assertEquals(listOf("100 MB", "500 MB", "1 GB", "3 GB", "10 GB", "Unrestricted"), ReadingCacheLimit.entries.map { it.label })
        assertEquals(ReadingCacheLimit.Gb1, ReadingCacheLimit.Default)
        assertEquals(ReadingCacheLimit.Gb3, ReadingCacheLimit.ofStored("gb3"))
        assertEquals(ReadingCacheLimit.Gb1, ReadingCacheLimit.ofStored("nonsense"))
        assertEquals(ReadingCacheLimit.UNLIMITED_CAP_BYTES, ReadingCacheLimit.Unrestricted.cacheBytes)
        assertEquals(1_000_000_000L, ReadingCacheLimit.Gb1.cacheBytes)
    }
}
