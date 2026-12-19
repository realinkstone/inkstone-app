package moe.boundless.feature.reader.novel.marks

import moe.boundless.core.model.reader.NovelReaderSettings
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.rules.NovelSelection
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The answers to the one time offer of text selection: Turn On and Not Now. */
class SelectionOfferTest {
    private fun MarksRig.offered() {
        start()
        laidOut()
        send(ReaderEvent.Tap(0.5, 0.5, longTap = true))
        assertEquals(ReaderSheet.SelectionOffer, state.sheet)
    }

    @Test
    fun `Turn On switches Show Actions On Long Tap on and closes the offer`() =
        runMarksTest {
            offered()
            assertFalse(stored.showActionsOnLongTap)

            send(ReaderEvent.AcceptSelectionOffer)

            assertTrue(stored.showActionsOnLongTap)
            assertTrue(state.novelSettings.showActionsOnLongTap)
            assertNull(state.sheet)
        }

    @Test
    fun `after Turn On the text can be selected and a long tap offers nothing`() =
        runMarksTest {
            offered()
            send(ReaderEvent.AcceptSelectionOffer)

            send(ReaderEvent.Tap(0.5, 0.5, longTap = true))

            assertTrue(NovelSelection.selectable(state.novelSettings, fixture.device))
            assertNull(state.sheet)
        }

    @Test
    fun `Not Now only closes the offer and leaves the setting off`() =
        runMarksTest {
            offered()

            send(ReaderEvent.DeclineSelectionOffer)

            assertNull(state.sheet)
            assertFalse(stored.showActionsOnLongTap)
            assertTrue(stored.markSelectionOffered)
        }

    @Test
    fun `Not Now is final and the offer does not come again`() =
        runMarksTest {
            offered()
            send(ReaderEvent.DeclineSelectionOffer)

            send(ReaderEvent.Tap(0.5, 0.5, longTap = true))

            assertNull(state.sheet)
            assertFalse(stored.showActionsOnLongTap)
        }

    @Test
    fun `closing the offer any other way is not turning selection on`() =
        runMarksTest {
            offered()

            send(ReaderEvent.CloseSheet)

            assertNull(state.sheet)
            assertFalse(stored.showActionsOnLongTap)
        }

    @Test
    fun `the answers do nothing when no offer is open`() =
        runMarksTest {
            start()
            laidOut()
            val writes = fixture.preferences.writes

            send(ReaderEvent.AcceptSelectionOffer)
            send(ReaderEvent.DeclineSelectionOffer)

            assertFalse(stored.showActionsOnLongTap)
            assertEquals(writes, fixture.preferences.writes)
            assertNull(state.sheet)
            assertNull(state.message)
        }

    @Test
    fun `the answers leave another sheet alone`() =
        runMarksTest {
            start()
            laidOut()
            host.update { it.copy(sheet = ReaderSheet.QuickSettings) }

            send(ReaderEvent.AcceptSelectionOffer)
            send(ReaderEvent.DeclineSelectionOffer)

            assertEquals(ReaderSheet.QuickSettings, state.sheet)
            assertFalse(stored.showActionsOnLongTap)
        }

    @Test
    fun `a second Turn On changes nothing`() =
        runMarksTest {
            offered()
            send(ReaderEvent.AcceptSelectionOffer)
            val writes = fixture.preferences.writes

            send(ReaderEvent.AcceptSelectionOffer)

            assertEquals(writes, fixture.preferences.writes)
        }

    @Test
    fun `a refused write closes the offer and says the settings were not saved`() =
        runMarksTest(novel = NovelReaderSettings(markSelectionOffered = true, showActionsOnLongTap = false)) {
            start()
            laidOut()
            host.update { it.copy(sheet = ReaderSheet.SelectionOffer) }
            fixture.preferences.failWith = IllegalStateException("disk full")

            send(ReaderEvent.AcceptSelectionOffer)

            assertNull(state.sheet)
            assertFalse(stored.showActionsOnLongTap)
            val message = assertNotNull(state.message)
            assertTrue(message.isError)
            assertEquals(ReadingSettingsViewModel.WRITE_FAILED, message.text)
        }

    @Test
    fun `an offer answered while history is paused works the same`() =
        runMarksTest {
            fixture.incognito.set(true)
            offered()

            send(ReaderEvent.AcceptSelectionOffer)

            assertTrue(stored.showActionsOnLongTap)
        }
}
