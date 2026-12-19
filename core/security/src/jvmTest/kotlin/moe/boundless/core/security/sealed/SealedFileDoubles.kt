package moe.boundless.core.security.sealed

import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.test.assertIs

/** A directory of its own under the system temp directory, and the helpers to look at and damage the files in it. */
internal class TempSecrets {
    val fileSystem: FileSystem = FileSystem.SYSTEM
    private val root: Path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-secrets-test-${Random.nextLong().toULong().toString(16)}"
    private var runs = 0

    /** The secrets file of a fresh run. Its directories do not exist yet, as on a first launch. */
    fun newFile(): Path = root / "run${runs++}" / "secrets" / "v1.bin"

    fun cleanUp() {
        fileSystem.deleteRecursively(root, mustExist = false)
    }

    fun bytes(file: Path): ByteArray = fileSystem.read(file) { readByteArray() }

    fun entries(file: Path): Map<String, ByteArray> = checkNotNull(SealedFileFormat.decode(bytes(file)))

    /** Rewrites the file with [change] applied to its entries, as someone with the file in hand could. */
    fun edit(
        file: Path,
        change: (MutableMap<String, ByteArray>) -> Unit,
    ) {
        val entries = entries(file).toMutableMap()
        change(entries)
        overwrite(file, SealedFileFormat.encode(entries))
    }

    fun overwrite(
        file: Path,
        bytes: ByteArray,
    ) {
        fileSystem.createDirectories(checkNotNull(file.parent))
        fileSystem.write(file) { write(bytes) }
    }
}

internal suspend fun SecretStore.read(key: String): String? = assertIs<Outcome.Success<String?>>(get(key)).value

internal suspend fun SecretStore.write(
    key: String,
    value: String,
) = assertIs<Outcome.Success<Unit>>(put(key, value))

/** Refuses to seal or to open when told to, the way a keystore that is locked or failing does. */
internal class RefusableSealer(
    private val delegate: Sealer,
) : Sealer {
    var refuseSeal = false
    var refuseOpen = false

    override fun seal(
        plain: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray> = if (refuseSeal) storageFailure() else delegate.seal(plain, associatedData)

    override fun open(
        sealed: ByteArray,
        associatedData: ByteArray,
    ): Outcome<ByteArray?> = if (refuseOpen) storageFailure() else delegate.open(sealed, associatedData)
}

/** Fails the rename that puts a new file in place, the last step of a write, as a full disk or a killed process would. */
internal class FailingMoveFileSystem(
    delegate: FileSystem,
) : ForwardingFileSystem(delegate) {
    @Volatile
    var failMoves = false

    override fun atomicMove(
        source: Path,
        target: Path,
    ) {
        if (failMoves) throw IOException("disk full")
        super.atomicMove(source, target)
    }
}

/** Counts the renames, which are the writes, and how many ran at once. */
internal class ProbingFileSystem(
    delegate: FileSystem,
) : ForwardingFileSystem(delegate) {
    private val running = AtomicInteger()
    private val peak = AtomicInteger()
    private val finished = AtomicInteger()

    val moves: Int get() = finished.get()
    val mostAtOnce: Int get() = peak.get()

    override fun atomicMove(
        source: Path,
        target: Path,
    ) {
        val now = running.incrementAndGet()
        peak.updateAndGet { maxOf(it, now) }
        try {
            // Long enough that two unserialized writers would overlap.
            Thread.sleep(2)
            super.atomicMove(source, target)
        } finally {
            running.decrementAndGet()
            finished.incrementAndGet()
        }
    }
}

/** Holds the first rename until the test lets it go, so a second put can be seen waiting behind it. */
internal class GatedFileSystem(
    delegate: FileSystem,
) : ForwardingFileSystem(delegate) {
    private val armed = AtomicBoolean(true)
    private val entered = CountDownLatch(1)
    private val released = CountDownLatch(1)

    /** Blocks the calling thread until the first rename has started. */
    fun awaitHeld(): Boolean = entered.await(10, TimeUnit.SECONDS)

    fun release() = released.countDown()

    override fun atomicMove(
        source: Path,
        target: Path,
    ) {
        if (armed.compareAndSet(true, false)) {
            entered.countDown()
            released.await(10, TimeUnit.SECONDS)
        }
        super.atomicMove(source, target)
    }
}
