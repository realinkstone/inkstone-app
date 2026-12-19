package moe.boundless.feature.settings.permissions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PermissionRulesTest {
    private fun report(
        id: PermissionId,
        status: PermissionStatus,
        canPrompt: Boolean = false,
        canOpenSettings: Boolean = false,
    ) = PermissionReport(id, status, canPrompt, canOpenSettings)

    @Test
    fun `the rows come in the order of the page whatever order the platform reads them in`() {
        val read =
            listOf(
                report(PermissionId.Camera, PermissionStatus.NotAsked),
                report(PermissionId.Notifications, PermissionStatus.Granted),
                report(PermissionId.DownloadFolder, PermissionStatus.Granted),
                report(PermissionId.InstallUpdates, PermissionStatus.Denied),
                report(PermissionId.Background, PermissionStatus.Limited),
            )

        assertEquals(
            listOf(
                PermissionId.Notifications,
                PermissionId.Background,
                PermissionId.InstallUpdates,
                PermissionId.DownloadFolder,
                PermissionId.Camera,
            ),
            PermissionRules.ordered(read).map { it.id },
        )
    }

    @Test
    fun `the page order puts notifications first and live updates right after them`() {
        assertEquals(PermissionId.Notifications, PermissionId.entries.first())
        assertEquals(PermissionId.LiveUpdates, PermissionId.entries[1])
    }

    @Test
    fun `a permission read twice has one row with the first reading`() {
        val read =
            listOf(
                report(PermissionId.Notifications, PermissionStatus.Denied),
                report(PermissionId.Notifications, PermissionStatus.Granted),
            )

        assertEquals(listOf(PermissionStatus.Denied), PermissionRules.ordered(read).map { it.status })
    }

    @Test
    fun `a permission that is on offers nothing`() {
        val on = report(PermissionId.Notifications, PermissionStatus.Granted, canPrompt = true, canOpenSettings = true)

        assertEquals(PermissionAction.NoAction, PermissionRules.action(on))
    }

    @Test
    fun `the system's question comes before its settings`() {
        val askable = report(PermissionId.Notifications, PermissionStatus.NotAsked, canPrompt = true, canOpenSettings = true)

        assertEquals(PermissionAction.Allow, PermissionRules.action(askable))
    }

    @Test
    fun `a refusal the app cannot ask again sends the reader to the settings`() {
        val refused = report(PermissionId.Notifications, PermissionStatus.Denied, canPrompt = false, canOpenSettings = true)

        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(refused))
    }

    @Test
    fun `a permission with nothing to ask and nowhere to go offers nothing`() {
        val stuck = report(PermissionId.Biometrics, PermissionStatus.NotReady)

        assertEquals(PermissionAction.NoAction, PermissionRules.action(stuck))
    }

    @Test
    fun `a rule the reader cannot change offers nothing even when the settings exist`() {
        val restricted = report(PermissionId.Camera, PermissionStatus.Restricted, canPrompt = true, canOpenSettings = true)

        assertEquals(PermissionAction.NoAction, PermissionRules.action(restricted))
    }

    @Test
    fun `a limited permission can be opened in the settings`() {
        val optimized = report(PermissionId.Background, PermissionStatus.Limited, canOpenSettings = true)

        assertEquals(PermissionAction.OpenSettings, PermissionRules.action(optimized))
    }

    @Test
    fun `a downloads folder that cannot be opened is picked again in the app`() {
        val lost = report(PermissionId.DownloadFolder, PermissionStatus.NotReady, canOpenSettings = true)
        val fine = report(PermissionId.DownloadFolder, PermissionStatus.Granted)

        assertEquals(PermissionAction.ChooseFolder, PermissionRules.action(lost))
        assertEquals(PermissionAction.NoAction, PermissionRules.action(fine))
    }

    @Test
    fun `only the statuses the reader can act on need attention`() {
        assertTrue(PermissionRules.needsAttention(PermissionStatus.NotAsked))
        assertTrue(PermissionRules.needsAttention(PermissionStatus.Denied))
        assertTrue(PermissionRules.needsAttention(PermissionStatus.NotReady))
        assertFalse(PermissionRules.needsAttention(PermissionStatus.Granted))
        assertFalse(PermissionRules.needsAttention(PermissionStatus.Limited))
        assertFalse(PermissionRules.needsAttention(PermissionStatus.Restricted))
    }

    @Test
    fun `the summary counts the rows that need the reader`() {
        val items =
            PermissionRules.items(
                listOf(
                    report(PermissionId.Notifications, PermissionStatus.Denied, canOpenSettings = true),
                    report(PermissionId.Background, PermissionStatus.Limited, canOpenSettings = true),
                    report(PermissionId.Camera, PermissionStatus.NotAsked, canPrompt = true),
                    report(PermissionId.Photos, PermissionStatus.Granted),
                    report(PermissionId.ICloud, PermissionStatus.Restricted),
                ),
            )

        assertEquals(2, PermissionRules.attention(items))
    }

    @Test
    fun `nothing to read is everything set`() {
        assertEquals(0, PermissionRules.attention(emptyList()))
    }

    @Test
    fun `every status has a tone and good means on`() {
        for (status in PermissionStatus.entries) PermissionRules.tone(status)
        assertEquals(PermissionTone.Good, PermissionRules.tone(PermissionStatus.Granted))
        assertEquals(PermissionTone.Bad, PermissionRules.tone(PermissionStatus.Denied))
        assertEquals(PermissionTone.Neutral, PermissionRules.tone(PermissionStatus.Restricted))
        assertEquals(PermissionTone.Caution, PermissionRules.tone(PermissionStatus.NotAsked))
    }

    @Test
    fun `an item carries the status and the action the rules give it`() {
        val item = PermissionRules.item(report(PermissionId.Photos, PermissionStatus.NotAsked, canPrompt = true))

        assertEquals(PermissionItem(PermissionId.Photos, PermissionStatus.NotAsked, PermissionAction.Allow), item)
    }
}
