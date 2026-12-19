package moe.boundless.data.backup.container

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException
import okio.Path
import okio.use
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PlainContainerTest {
    private val payload = """{"version":1,"library":[{"extensionId":"asurascans","mangaId":"ode-of-the-brave"}]}"""

    private fun PlainContainer.writeGzip(
        path: Path,
        bytes: ByteArray,
    ) {
        val sink = assertIs<Outcome.Success<BufferedSink>>(create(path)).value
        sink.write(bytes)
        sink.close()
    }

    private fun PlainContainer.writeZeros(
        path: Path,
        mebibytes: Int,
    ) {
        val sink = assertIs<Outcome.Success<BufferedSink>>(create(path)).value
        val zeros = ByteArray(1 shl 20)
        repeat(mebibytes) { sink.write(zeros) }
        sink.close()
    }

    private fun PlainContainer.opened(path: Path): BufferedSource = assertIs<Outcome.Success<BufferedSource>>(open(path)).value

    @Test
    fun `a payload round trips through gzip`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")

            container.writeGzip(path, payload.encodeToByteArray())

            assertEquals(payload, container.opened(path).use { it.readUtf8() })
        }

    @Test
    fun `a written file starts with the gzip magic number`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")

            container.writeGzip(path, payload.encodeToByteArray())
            val head = files.read(path)

            assertEquals(0x1F, head[0].toInt() and 0xFF)
            assertEquals(0x8B, head[1].toInt() and 0xFF)
            assertEquals(ContainerKind.Gzip, ContainerSniffer.sniff(head))
        }

    @Test
    fun `a legacy plain json file passes through unchanged`() =
        TempFiles.use { files ->
            val path = files.write("legacy.json", payload.encodeToByteArray())

            assertEquals(payload, PlainContainer().opened(path).use { it.readUtf8() })
        }

    @Test
    fun `a protobuf file already inflated passes through unchanged`() =
        TempFiles.use { files ->
            val bytes = byteArrayOf(0x0A, 0xE4.toByte(), 0x4A, 0x08, 0x01)
            val path = files.write("backup.tachibk", bytes)

            assertContentEquals(bytes, PlainContainer().opened(path).use { it.readByteArray() })
        }

    @Test
    fun `an empty file reads as empty`() =
        TempFiles.use { files ->
            val path = files.write("empty", ByteArray(0))

            assertEquals(0, PlainContainer().opened(path).use { it.readByteArray() }.size)
        }

    @Test
    fun `the inflated source can be sniffed before it is read`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")
            container.writeGzip(path, payload.encodeToByteArray())

            container.opened(path).use { source ->
                assertEquals(ContainerKind.Json, ContainerSniffer.sniff(source))
                assertEquals(payload, source.readUtf8())
            }
        }

    @Test
    fun `a missing file is not found`() =
        TempFiles.use { files ->
            val failure = assertIs<Outcome.Failure>(PlainContainer().open(files.file("nothing")))

            assertIs<AppError.NotFound>(failure.error)
        }

    @Test
    fun `a directory is not a backup`() =
        TempFiles.use { files ->
            val failure = assertIs<Outcome.Failure>(PlainContainer().open(files.dir))

            assertIs<AppError.NotFound>(failure.error)
        }

    @Test
    fun `a gzip bomb stops at the cap`() =
        TempFiles.use { files ->
            val container = PlainContainer(maxExpandedBytes = 1L shl 20)
            val path = files.file("bomb.gz")
            container.writeZeros(path, mebibytes = 8)

            assertFailsWith<ExpandedSizeException> { container.opened(path).use { it.skip(Long.MAX_VALUE) } }
        }

    @Test
    fun `a payload of exactly the cap is read`() =
        TempFiles.use { files ->
            val container = PlainContainer(maxExpandedBytes = 4096)
            val path = files.file("edge.gz")
            container.writeGzip(path, ByteArray(4096))

            assertEquals(4096, container.opened(path).use { it.readByteArray() }.size)

            container.writeGzip(path, ByteArray(4097))
            assertFailsWith<ExpandedSizeException> { container.opened(path).use { it.readByteArray() } }
        }

    @Test
    fun `a gzip bomb past the real cap is refused`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("bomb.gz")
            container.writeZeros(path, mebibytes = 257)

            assertFailsWith<ExpandedSizeException> { container.opened(path).use { it.skip(Long.MAX_VALUE) } }
        }

    @Test
    fun `inflating a bomb fails as invalid input and leaves nothing behind`() =
        TempFiles.use { files ->
            val container = PlainContainer(maxExpandedBytes = 1L shl 20)
            val path = files.file("bomb.gz")
            val target = files.file("out")
            container.writeZeros(path, mebibytes = 8)

            val failure = assertIs<Outcome.Failure>(container.inflateTo(path, target))

            assertIs<AppError.InvalidInput>(failure.error)
            assertEquals(ContainerErrors.TOO_LARGE, failure.error.message)
            assertFalse(files.exists(target))
        }

    @Test
    fun `a plain file past the cap is refused before it is read`() =
        TempFiles.use { files ->
            val path = files.write("big.json", ByteArray(2049) { 0x20 })

            val failure = assertIs<Outcome.Failure>(PlainContainer(maxExpandedBytes = 2048).open(path))

            assertIs<AppError.InvalidInput>(failure.error)
        }

    @Test
    fun `damaged gzip data fails as invalid input and leaves nothing behind`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")
            val target = files.file("out")
            container.writeGzip(path, payload.encodeToByteArray())
            val whole = files.read(path)
            val cut = files.write("cut.gz", whole.copyOf(whole.size - 6))

            val failure = assertIs<Outcome.Failure>(container.inflateTo(cut, target))

            assertIs<AppError.InvalidInput>(failure.error)
            assertEquals(ContainerErrors.DAMAGED, failure.error.message)
            assertFalse(files.exists(target))
            assertFailsWith<IOException> { container.opened(cut).use { it.readByteArray() } }
        }

    @Test
    fun `inflating writes the payload`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")
            val target = files.file("out")
            container.writeGzip(path, payload.encodeToByteArray())

            assertIs<Outcome.Success<Unit>>(container.inflateTo(path, target))

            assertEquals(payload, files.read(target).decodeToString())
        }

    @Test
    fun `a gzip file is smaller than the json it holds`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")
            val big = (1..500).joinToString(",", "[", "]") { """{"extensionId":"asurascans","mangaId":"title-$it"}""" }
            container.writeGzip(path, big.encodeToByteArray())

            assertTrue(files.read(path).size < big.length / 2)
        }

    @Test
    fun `a gzip file is never read as encrypted and neither is json`() =
        TempFiles.use { files ->
            val container = PlainContainer()
            val path = files.file("a.boundlessbk")
            container.writeGzip(path, payload.encodeToByteArray())

            assertFalse(ContainerSniffer.looksLikeEncrypted(files.read(path)))
            assertFalse(ContainerSniffer.looksLikeEncrypted(payload.encodeToByteArray()))
        }

    @Test
    fun `creating a file in a missing directory fails as storage`() =
        TempFiles.use { files ->
            val failure = assertIs<Outcome.Failure>(PlainContainer().create(files.file("no-dir") / "x.gz"))

            assertIs<AppError.Storage>(failure.error)
        }
}
