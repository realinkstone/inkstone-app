package moe.boundless.desktop.ui.shell

import moe.boundless.core.model.updates.AppUpdateStatus
import moe.boundless.core.model.updates.UpdateCheckResult
import moe.boundless.core.model.updates.UpdateInfo
import moe.boundless.desktop.platform.DownloadPresence
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppTrayTest {
    @Test
    fun `the tray notification says what the check found`() {
        val available = UpdateCheckResult(AppUpdateStatus.Available, UpdateInfo("3.5.0", "https://github.com/x"))

        assertTrue("3.5.0" in updateCheckText(available))
        assertEquals("You have the newest version.", updateCheckText(UpdateCheckResult.UpToDate))
        assertTrue("did not finish" in updateCheckText(UpdateCheckResult.Failed))
    }

    @Test
    fun `the tooltip counts the chapters`() {
        assertEquals("Inkstone", trayTooltip(DownloadPresence()))
        assertEquals("Inkstone: downloading 1 chapter", trayTooltip(DownloadPresence(active = true, chapters = 1)))
        assertEquals("Inkstone: downloading 4 chapters", trayTooltip(DownloadPresence(active = true, chapters = 4)))
    }

    @Test
    fun `an opened file is named in the notice`() {
        assertTrue("Issue 1.cbz" in openedFileNotice(Path.of("C:/Comics/Issue 1.cbz")))
    }
}
