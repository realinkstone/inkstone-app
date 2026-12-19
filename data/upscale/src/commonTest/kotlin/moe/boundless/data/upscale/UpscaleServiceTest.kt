package moe.boundless.data.upscale

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import moe.boundless.core.images.ImageRef
import okio.FileSystem
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class UpscaleServiceTest {
    private val root = tempDirectory()
    private val images = FakeImages()
    private var now = 0L
    private val jobs = ArrayList<Job>()

    @AfterTest
    fun cleanUp() {
        jobs.forEach { it.cancel() }
        FileSystem.SYSTEM.deleteRecursively(root)
    }

    private fun TestScope.service(
        engines: FakeEngines = FakeEngines(),
        store: FakeStore = FakeStore(UpscaleBenchmark(60, gpu = false)),
    ): UpscaleService {
        val cache = UpscaleCache(FileSystem.SYSTEM, root, { now++ })
        // Not the background scope: advanceUntilIdle leaves the work of a background scope undone.
        val dispatcher = StandardTestDispatcher(testScheduler)
        val job = Job()
        jobs += job
        return UpscaleService(cache, images, engines, store, CoroutineScope(dispatcher + job), workDispatcher = dispatcher)
    }

    private fun ref(url: String) = ImageRef(url)

    @Test
    fun `a cover is upscaled once written to the cache and found there next time`() =
        runTest {
            images.add("https://x/c.jpg", 60, 90)
            val service = service()
            advanceUntilIdle()

            val path = service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, targetWidth = 300, owner = "a")

            assertNotNull(path)
            assertEquals(listOf(120 to 180), images.encoded)
            assertEquals(path, service.lookup("https://x/c.jpg"))

            val again = service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, targetWidth = 300, owner = "b")
            assertEquals(path, again)
            assertEquals(1, images.opened.size)
        }

    @Test
    fun `a source already sharp enough is skipped and remembered so it is not opened again`() =
        runTest {
            images.add("https://x/big.jpg", 1000, 1500)
            val service = service()
            advanceUntilIdle()

            assertNull(service.request(ref("https://x/big.jpg"), UpscaleKind.Cover, targetWidth = 300, targetHeight = 400, owner = "a"))
            assertNull(service.request(ref("https://x/big.jpg"), UpscaleKind.Cover, targetWidth = 300, targetHeight = 400, owner = "b"))
            assertEquals(1, images.opened.size)
            // Shown larger than the source later, it is worth another look.
            val big = service.request(ref("https://x/big.jpg"), UpscaleKind.Cover, targetWidth = 3000, targetHeight = 4000, owner = "c")
            assertNotNull(big)
            assertEquals(2, images.opened.size)
        }

    @Test
    fun `an animation a transparent picture and an unreadable one give nothing`() =
        runTest {
            images.add("https://x/anim.gif", 50, 50, frames = 4)
            images.add("https://x/clear.png", 50, 50, alpha = 100)
            images.pictures["https://x/broken"] = FakeImages.Picture(null, null)
            val service = service()
            advanceUntilIdle()

            for (url in listOf("https://x/anim.gif", "https://x/clear.png", "https://x/broken", "https://x/missing")) {
                assertNull(service.request(ref(url), UpscaleKind.Cover, targetWidth = 500, owner = url), url)
            }
            assertTrue(images.encoded.isEmpty())
        }

    @Test
    fun `a device with no engine does nothing at all`() =
        runTest {
            images.add("https://x/c.jpg", 60, 90)
            val service = service(FakeEngines(isSupported = false))
            advanceUntilIdle()

            assertFalse(service.status.value.supported)
            assertNull(service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, targetWidth = 300, owner = "a"))
            assertTrue(images.opened.isEmpty())
        }

    @Test
    fun `an engine that will not start stops the service after the second failure`() =
        runTest {
            images.add("https://x/a.jpg", 60, 90)
            images.add("https://x/b.jpg", 60, 90)
            images.add("https://x/c.jpg", 60, 90)
            val service = service(FakeEngines(fails = true))
            advanceUntilIdle()

            assertNull(service.request(ref("https://x/a.jpg"), UpscaleKind.Cover, 300, owner = 1))
            assertFalse(service.status.value.broken)
            assertNull(service.request(ref("https://x/b.jpg"), UpscaleKind.Cover, 300, owner = 1))
            assertTrue(service.status.value.broken)
            assertNull(service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, 300, owner = 1))
            assertEquals(2, images.opened.size)
        }

    @Test
    fun `pages run before covers pages in reading order and covers newest first`() =
        runTest {
            for (name in listOf("c1", "c2", "p1", "p2", "p3")) images.add("https://x/$name.jpg", 60, 90)
            val gate = CompletableDeferred<Unit>()
            images.gate = gate
            val store = FakeStore(UpscaleBenchmark(50, gpu = false))
            val service = service(store = store)
            advanceUntilIdle()

            val results =
                listOf(
                    "c1" to UpscaleKind.Cover,
                    "c2" to UpscaleKind.Cover,
                    "p1" to UpscaleKind.Page,
                    "p2" to UpscaleKind.Page,
                    "p3" to UpscaleKind.Page,
                ).map { (name, kind) -> async { service.request(ref("https://x/$name.jpg"), kind, 300, owner = name) } }
            advanceUntilIdle()
            // The first request started alone, before the others were asked for; the rest wait behind it.
            gate.complete(Unit)
            advanceUntilIdle()
            results.forEach { assertNotNull(it.await()) }

            assertEquals(
                listOf("https://x/c1.jpg", "https://x/p1.jpg", "https://x/p2.jpg", "https://x/p3.jpg", "https://x/c2.jpg"),
                images.opened,
            )
        }

    @Test
    fun `a queued job whose only owner let go is dropped`() =
        runTest {
            images.add("https://x/first.jpg", 60, 90)
            images.add("https://x/second.jpg", 60, 90)
            val gate = CompletableDeferred<Unit>()
            images.gate = gate
            val service = service()
            advanceUntilIdle()

            val first = async { service.request(ref("https://x/first.jpg"), UpscaleKind.Cover, 300, owner = "a") }
            advanceUntilIdle()
            val second = async { service.request(ref("https://x/second.jpg"), UpscaleKind.Cover, 300, owner = "b") }
            advanceUntilIdle()
            service.release("https://x/second.jpg", "b")
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertNotNull(first.await())
            assertNull(second.await())
            assertEquals(listOf("https://x/first.jpg"), images.opened)
        }

    @Test
    fun `a running page stops when its last owner lets go`() =
        runTest {
            images.add("https://x/page.jpg", 400, 900)
            val gate = CompletableDeferred<Unit>()
            images.gate = gate
            val service = service()
            advanceUntilIdle()

            val page = async { service.request(ref("https://x/page.jpg"), UpscaleKind.Page, 1000, owner = "view") }
            advanceUntilIdle()
            assertEquals(1, images.opened.size)
            service.release("https://x/page.jpg", "view")
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertNull(page.await())
            assertTrue(images.encoded.isEmpty())
            assertNull(service.lookup("https://x/page.jpg"))
        }

    @Test
    fun `a running cover finishes even after its owner lets go because it is cheap and kept`() =
        runTest {
            images.add("https://x/cover.jpg", 60, 90)
            val gate = CompletableDeferred<Unit>()
            images.gate = gate
            val service = service()
            advanceUntilIdle()

            val cover = async { service.request(ref("https://x/cover.jpg"), UpscaleKind.Cover, 300, owner = "view") }
            advanceUntilIdle()
            service.release("https://x/cover.jpg", "view")
            advanceUntilIdle()
            gate.complete(Unit)
            advanceUntilIdle()

            assertNotNull(cover.await())
            assertNotNull(service.lookup("https://x/cover.jpg"))
        }

    @Test
    fun `pages are refused until the benchmark says the device keeps up`() =
        runTest {
            images.add("https://x/page.jpg", 400, 900)
            val slow = service(store = FakeStore(UpscaleBenchmark(900, gpu = false)))
            advanceUntilIdle()
            assertFalse(slow.status.value.pagesAvailable)
            assertNull(slow.request(ref("https://x/page.jpg"), UpscaleKind.Page, 1000, owner = "a"))

            val fast = service(store = FakeStore(UpscaleBenchmark(60, gpu = false)))
            advanceUntilIdle()
            assertTrue(fast.status.value.pagesAvailable)
            assertTrue(fast.status.value.coversAvailable)
        }

    @Test
    fun `the benchmark measures the CPU tries the GPU on a fast device and keeps the result`() =
        runTest {
            val store = FakeStore(null)
            val engines = FakeEngines(gpuWorks = true)
            val service = service(engines, store)
            advanceUntilIdle()
            assertNull(service.status.value.benchmark)

            service.ensureBenchmark()
            advanceUntilIdle()

            assertEquals(listOf(false, true), engines.asked)
            assertNotNull(service.status.value.benchmark)
            assertEquals(service.status.value.benchmark, store.stored)
            assertFalse(store.probeUnfinished)
            assertFalse(service.status.value.isBenchmarking)
        }

    @Test
    fun `a GPU that was ruled out by an unfinished probe is never tried again`() =
        runTest {
            val store = FakeStore(null, probeUnfinished = true)
            val engines = FakeEngines()
            val service = service(engines, store)
            advanceUntilIdle()

            service.ensureBenchmark()
            advanceUntilIdle()

            assertEquals(listOf(false), engines.asked)
            assertFalse(
                service.status.value.benchmark
                    ?.gpu == true,
            )
        }

    @Test
    fun `a GPU that falls back to the CPU does not count as a GPU`() =
        runTest {
            val store = FakeStore(null)
            val engines = FakeEngines(gpuWorks = false)
            val service = service(engines, store)
            advanceUntilIdle()

            service.ensureBenchmark()
            advanceUntilIdle()

            assertFalse(
                service.status.value.benchmark
                    ?.gpu == true,
            )
        }

    @Test
    fun `a benchmark that was made is not made again`() =
        runTest {
            val engines = FakeEngines()
            val service = service(engines, FakeStore(UpscaleBenchmark(70, gpu = false)))
            advanceUntilIdle()

            service.ensureBenchmark()
            advanceUntilIdle()

            assertTrue(engines.asked.isEmpty())
        }

    @Test
    fun `a background app pauses the queue until it returns`() =
        runTest {
            images.add("https://x/c.jpg", 60, 90)
            val service = service()
            advanceUntilIdle()
            service.setPaused(true)
            advanceUntilIdle()

            val waiting = async { service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, 300, owner = "a") }
            advanceUntilIdle()
            assertTrue(images.opened.isEmpty())

            service.setPaused(false)
            advanceUntilIdle()
            assertNotNull(waiting.await())
        }

    @Test
    fun `forgetting a copy shows the original for the rest of the session`() =
        runTest {
            images.add("https://x/c.jpg", 60, 90)
            val service = service()
            advanceUntilIdle()
            assertNotNull(service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, 300, owner = "a"))

            service.forget("https://x/c.jpg")

            assertNull(service.lookup("https://x/c.jpg"))
            assertNull(service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, 300, owner = "b"))
        }

    @Test
    fun `clearing the cache empties it`() =
        runTest {
            images.add("https://x/c.jpg", 60, 90)
            val service = service()
            advanceUntilIdle()
            service.request(ref("https://x/c.jpg"), UpscaleKind.Cover, 300, owner = "a")
            assertTrue(service.cacheSizeBytes() > 0)

            service.clearCache()

            assertEquals(0L, service.cacheSizeBytes())
        }
}
