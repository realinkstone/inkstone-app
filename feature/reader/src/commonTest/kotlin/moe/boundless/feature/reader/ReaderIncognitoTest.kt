package moe.boundless.feature.reader

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import moe.boundless.core.model.security.IncognitoRule
import moe.boundless.core.model.security.TitleSafety
import moe.boundless.data.testing.testManga
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Source Safety incognito rule at the open of a chapter: nothing, a hold on incognito, or a question first. */
class ReaderIncognitoTest {
    private val signedIn = ContentRules(ContentSettings(matureAction = ContentAction.Show), signedIn = true)
    private val mature = testManga(MANGA, contentRating = ContentRating.Mature)

    @Test
    fun `with the rule on Never nothing is held`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Never) }
            settle()
            assertEquals(ReaderPhase.Ready, state.phase)
            assertFalse(incognito.active.value)
        }

    @Test
    fun `with the rule on Always a mature title is read in incognito for as long as it is open`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Always) }
            settle()
            assertEquals(ReaderPhase.Ready, state.phase)
            assertTrue(incognito.active.value)
            assertEquals("it is rated Mature", incognito.leaseReason.value)
            assertTrue(assertNotNull(state.title).incognito)
            close()
            assertFalse(incognito.active.value)
        }

    @Test
    fun `a safe title is never held whatever the rule`() =
        runReaderTest {
            safety.update { it.copy(incognitoRule = IncognitoRule.Always) }
            settle()
            assertEquals(ReaderPhase.Ready, state.phase)
            assertFalse(incognito.active.value)
        }

    @Test
    fun `a title under the minimum level is not held`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Always, incognitoMinLevel = TitleSafety.Restricted) }
            settle()
            assertFalse(incognito.active.value)
        }

    @Test
    fun `with the rule on Ask the question comes first and the title waits`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            assertEquals("Mature", assertNotNull(state.incognitoAsk).safetyLabel)
            assertEquals(ReaderPhase.Opening, state.phase)
            assertFalse(incognito.active.value)
        }

    @Test
    fun `reading in incognito holds it and remembers the answer`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            send(ReaderEvent.AnswerIncognitoAsk(IncognitoChoice.ReadIncognito))
            settle()
            assertEquals(ReaderPhase.Ready, state.phase)
            assertNull(state.incognitoAsk)
            assertTrue(incognito.active.value)
            assertEquals("you chose to read it in incognito", incognito.leaseReason.value)
            assertEquals(true, incognito.askAnswerFor("$SRC|$MANGA"))
        }

    @Test
    fun `not this time opens the title with no hold and remembers the answer`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            send(ReaderEvent.AnswerIncognitoAsk(IncognitoChoice.NotThisTime))
            settle()
            assertEquals(ReaderPhase.Ready, state.phase)
            assertFalse(incognito.active.value)
            assertEquals(false, incognito.askAnswerFor("$SRC|$MANGA"))
        }

    @Test
    fun `Always and Never change the rule so the question stops`() {
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            send(ReaderEvent.AnswerIncognitoAsk(IncognitoChoice.Always))
            settle()
            assertEquals(IncognitoRule.Always, safety.now.incognitoRule)
            assertTrue(incognito.active.value)
        }
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            send(ReaderEvent.AnswerIncognitoAsk(IncognitoChoice.Never))
            settle()
            assertEquals(IncognitoRule.Never, safety.now.incognitoRule)
            assertFalse(incognito.active.value)
        }
    }

    @Test
    fun `dismissing the question does not open the title`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Ask) }
            settle()
            send(ReaderEvent.AnswerIncognitoAsk(null))
            settle()
            assertNotNull(state.navRequest)
            assertIs<ReaderDestination.Close>(state.navRequest?.destination)
            assertFalse(state.phase == ReaderPhase.Ready)
            assertFalse(incognito.active.value)
        }

    @Test
    fun `switching incognito off opts the leased reading out and on opts it back in`() =
        runReaderTest(details = mature, rules = signedIn) {
            safety.update { it.copy(incognitoRule = IncognitoRule.Always) }
            settle()
            incognito.set(false)
            assertFalse(incognito.active.value)
            incognito.set(true)
            assertTrue(incognito.active.value)
        }

    @Test
    fun `an open reader holds the safety of its title until it closes`() =
        runReaderTest(details = mature, rules = signedIn) {
            settle()
            assertEquals(TitleSafety.Mature, openSafety.strictest.value)
            close()
            assertNull(openSafety.strictest.value)
        }

    @Test
    fun `a safe title holds safe`() =
        runReaderTest {
            settle()
            assertEquals(TitleSafety.Safe, openSafety.strictest.value)
        }
}
