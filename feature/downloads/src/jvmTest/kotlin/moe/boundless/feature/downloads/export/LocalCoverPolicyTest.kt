package moe.boundless.feature.downloads.export

import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LocalCoverPolicyTest {
    private val base = Files.createTempDirectory("cover-policy").toFile().toOkioPath()
    private val own = base / "own"
    private val other = base / "other"
    private val policy = LocalCoverPolicy(FileSystem.SYSTEM) { listOf(own) }

    private fun file(path: Path): Path {
        FileSystem.SYSTEM.createDirectories(path.parent!!)
        FileSystem.SYSTEM.write(path) { writeUtf8("png") }
        return path
    }

    @Test
    fun `a file below an own folder is allowed`() =
        runTest {
            val cover = file(own / "a" / "cover.png")

            assertNotNull(policy.allowed(cover))
        }

    @Test
    fun `a file outside the own folders is refused`() =
        runTest {
            assertNull(policy.allowed(file(other / "secret.png")))
        }

    @Test
    fun `a dot dot climb out of an own folder is refused`() =
        runTest {
            file(other / "secret.png")

            assertNull(policy.allowed(own / ".." / "other" / "secret.png"))
        }

    @Test
    fun `a link out of an own folder is refused`() =
        runTest {
            val target = file(other / "secret.png")
            FileSystem.SYSTEM.createDirectories(own)
            FileSystem.SYSTEM.createSymlink(own / "link.png", target)

            assertNull(policy.allowed(own / "link.png"))
        }

    @Test
    fun `a missing file and the folder itself are refused`() =
        runTest {
            FileSystem.SYSTEM.createDirectories(own)

            assertNull(policy.allowed(own / "none.png"))
            assertNull(policy.allowed(own))
        }

    @Test
    fun `file addresses and plain paths are local and web addresses are not`() {
        assertEquals("/data/x.png", localPathOf("file:///data/x.png")?.toString())
        assertEquals("/data/x.png", localPathOf("/data/x.png")?.toString())
        assertNull(localPathOf("https://example.com/x.png"))
    }
}
