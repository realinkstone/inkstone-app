package app.inkstone.ui.app.update

import moe.boundless.core.model.updates.UpdateAsset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UpdateVersionsTest {
    @Test
    fun aHigherPartIsNewer() {
        assertTrue(UpdateFiles.isNewer("0.2.0", "0.1.0"))
        assertTrue(UpdateFiles.isNewer("0.1.1", "0.1.0"))
        assertTrue(UpdateFiles.isNewer("1.0.0", "0.9.9"))
        assertTrue(UpdateFiles.isNewer("0.10.0", "0.9.0"))
    }

    @Test
    fun theSameOrAnOlderVersionIsNeverNewer() {
        assertFalse(UpdateFiles.isNewer("0.1.0", "0.1.0"))
        assertFalse(UpdateFiles.isNewer("0.0.9", "0.1.0"))
        assertFalse(UpdateFiles.isNewer("0.9.0", "0.10.0"))
    }

    @Test
    fun aMissingVersionIsNeverNewer() {
        assertFalse(UpdateFiles.isNewer("", "0.1.0"))
        assertFalse(UpdateFiles.isNewer("0.2.0", ""))
    }

    @Test
    fun buildAndPrereleaseSuffixesReadAsTheirNumbers() {
        assertFalse(UpdateFiles.isNewer("0.1.0+200", "0.1.0"))
        assertTrue(UpdateFiles.isNewer("0.2.0-rc1", "0.1.9"))
    }
}

class UpdateAssetPickTest {
    private val release =
        listOf(
            "inkstone-v0.2.0-arm32.apk",
            "inkstone-v0.2.0-arm64.apk",
            "inkstone-v0.2.0-linux-amd64.deb",
            "inkstone-v0.2.0-macos-apple-silicon.dmg",
            "inkstone-v0.2.0-universal.apk",
            "inkstone-v0.2.0-windows-x64-setup.exe",
            "inkstone-v0.2.0-windows-x64.msi",
            "inkstone-v0.2.0-x86_64.apk",
            "SHA256SUMS.txt",
        ).map { UpdateAsset(it, "https://github.com/realinkstone/inkstone-app/releases/download/v0.2.0/$it", 1) }

    private fun pick(target: UpdateTarget) = UpdateFiles.pick(release, target)?.name

    @Test
    fun windowsTakesTheMsiNotTheSetupProgram() {
        assertEquals("inkstone-v0.2.0-windows-x64.msi", pick(UpdateTarget.Windows))
    }

    @Test
    fun appleSiliconTakesTheDiskImageAndIntelHasNone() {
        assertEquals("inkstone-v0.2.0-macos-apple-silicon.dmg", pick(UpdateTarget.Mac(appleSilicon = true)))
        assertNull(pick(UpdateTarget.Mac(appleSilicon = false)))
    }

    @Test
    fun linuxTakesTheDebOfItsProcessor() {
        assertEquals("inkstone-v0.2.0-linux-amd64.deb", pick(UpdateTarget.Linux("amd64")))
        assertNull(pick(UpdateTarget.Linux("arm64")))
    }

    @Test
    fun androidTakesTheApkOfItsFirstKnownAbi() {
        assertEquals("inkstone-v0.2.0-arm64.apk", pick(UpdateTarget.Android(listOf("arm64-v8a", "armeabi-v7a", "armeabi"))))
        assertEquals("inkstone-v0.2.0-arm32.apk", pick(UpdateTarget.Android(listOf("armeabi-v7a", "armeabi"))))
        assertEquals("inkstone-v0.2.0-x86_64.apk", pick(UpdateTarget.Android(listOf("x86_64", "x86"))))
    }

    @Test
    fun androidFallsBackToTheUniversalApk() {
        assertEquals("inkstone-v0.2.0-universal.apk", pick(UpdateTarget.Android(listOf("x86", "riscv64"))))
        val noSplit = release.filterNot { it.name.endsWith("-arm64.apk") }
        assertEquals("inkstone-v0.2.0-universal.apk", UpdateFiles.pick(noSplit, UpdateTarget.Android(listOf("arm64-v8a")))?.name)
    }

    @Test
    fun aFileThatIsNotInkstonesIsNeverPicked() {
        val stranger = listOf(UpdateAsset("other-windows-x64.msi", "https://github.com/x/y/z.msi", 1))
        assertNull(UpdateFiles.pick(stranger, UpdateTarget.Windows))
    }
}

class UpdateChecksumTest {
    private val sums =
        """
        05806808ff0cba6b6a2d415b3e198d6b6c9b6744ebb21a4784b2685ae1575e4a  inkstone-v0.1.0-arm32.apk
        9595AD609C4B5E9F115DFBC2DBCA7766C99BFBD73F0384B3C3561564AA0047FC *dist/inkstone-v0.1.0-windows-x64.msi
        not a line
        abc  inkstone-v0.1.0-short.deb
        """.trimIndent()

    @Test
    fun readsSha256SumsLinesInTextAndBinaryMode() {
        val parsed = UpdateFiles.parseSums(sums)
        assertEquals("05806808ff0cba6b6a2d415b3e198d6b6c9b6744ebb21a4784b2685ae1575e4a", parsed["inkstone-v0.1.0-arm32.apk"])
        // Binary mode, a folder in front and upper case hex all read the same.
        assertEquals("9595ad609c4b5e9f115dfbc2dbca7766c99bfbd73f0384b3c3561564aa0047fc", parsed["inkstone-v0.1.0-windows-x64.msi"])
        assertEquals(2, parsed.size)
    }

    @Test
    fun aFileTheSumsDoNotListHasNoChecksum() {
        assertNull(UpdateFiles.checksumFor(sums, "inkstone-v0.1.0-linux-amd64.deb"))
        assertNull(UpdateFiles.checksumFor(sums, "inkstone-v0.1.0-short.deb"))
    }

    @Test
    fun matchingIgnoresCaseAndRefusesABlankChecksum() {
        val sum = "05806808ff0cba6b6a2d415b3e198d6b6c9b6744ebb21a4784b2685ae1575e4a"
        assertTrue(UpdateFiles.matches(sum.uppercase(), sum))
        assertFalse(UpdateFiles.matches(sum, sum.replaceFirst('0', '1')))
        assertFalse(UpdateFiles.matches("", ""))
    }

    @Test
    fun onlySecureGithubAddressesAreTrusted() {
        assertTrue(UpdateFiles.isTrustedUrl("https://github.com/realinkstone/inkstone-app/releases/download/v0.1.0/SHA256SUMS.txt"))
        assertTrue(UpdateFiles.isTrustedUrl("https://objects.githubusercontent.com/a/b"))
        assertFalse(UpdateFiles.isTrustedUrl("http://github.com/realinkstone/inkstone-app"))
        assertFalse(UpdateFiles.isTrustedUrl("https://github.com.example.org/file.msi"))
        assertFalse(UpdateFiles.isTrustedUrl("https://github.com@example.org/file.msi"))
        assertFalse(UpdateFiles.isTrustedUrl("https://notgithub.com/file.msi"))
    }
}
