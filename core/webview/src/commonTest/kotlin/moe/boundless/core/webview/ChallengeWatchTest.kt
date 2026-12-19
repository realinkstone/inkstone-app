package moe.boundless.core.webview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChallengeWatchTest {
    @Test
    fun theEnglishTitleIsACheckWhateverTheDotsAndCase() {
        assertTrue(ChallengePage.isChallengeTitle("Just a moment..."))
        assertTrue(ChallengePage.isChallengeTitle("just a moment…"))
        assertTrue(ChallengePage.isChallengeTitle("  JUST A MOMENT  "))
    }

    @Test
    fun theProofOfWorkTitleIsACheckUntilItsPageHasRedirected() {
        assertTrue(ChallengePage.isChallengeTitle("MangaDex - Browser verification..."))
        assertFalse(ChallengePage.hasCleared("MangaDex - Browser verification...", 2_026))
        assertTrue(ChallengePage.hasCleared("", 4_000))
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(800, "MangaDex - Browser verification...", 2_026))
        assertTrue(watch.needsPerson)
        assertEquals(ChallengeWatch.Step.Cleared, watch.onSnapshot(2_300, "", 4_000))
    }

    @Test
    fun theAnubisAndVercelTitlesAreChecks() {
        assertTrue(ChallengePage.isChallengeTitle("Making sure you're not a bot!"))
        assertTrue(ChallengePage.isChallengeTitle("Making sure you\u2019re not a bot"))
        assertTrue(ChallengePage.isChallengeTitle("Vercel Security Checkpoint"))
        assertFalse(ChallengePage.hasCleared("Making sure you're not a bot!", 4_413))
        assertFalse(ChallengePage.isChallengeTitle("Making sure you have it all"))
        assertFalse(ChallengePage.isChallengeTitle("Not a bot detection guide"))
        assertFalse(ChallengePage.isChallengeTitle("Vercel"))
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(800, "Making sure you're not a bot!", 4_413))
        assertTrue(watch.needsPerson)
        assertEquals(ChallengeWatch.Step.Cleared, watch.onSnapshot(3_000, "LF git repositories", 60_000))
    }

    @Test
    fun aLocalisedTitleMustMatchExactly() {
        assertTrue(ChallengePage.isChallengeTitle("Un instant…"))
        assertTrue(ChallengePage.isChallengeTitle("请稍候"))
        assertFalse(ChallengePage.isChallengeTitle("Un momento de silencio"))
        assertFalse(ChallengePage.isChallengeTitle(""))
        assertFalse(ChallengePage.isChallengeTitle("One Piece Chapter 1"))
    }

    @Test
    fun realContentWithoutTheCheckTitleHasCleared() {
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Cleared, watch.onSnapshot(800, "Home", 5_000))
        assertFalse(watch.needsPerson)
    }

    @Test
    fun aShortPageHasNotClearedYet() {
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(800, "", 39))
    }

    @Test
    fun theCheckTitleKeepsTheAttemptWaitingUntilThirtySeconds() {
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(1_000, "Just a moment...", 9_000))
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(29_000, "Just a moment...", 9_000))
        assertEquals(ChallengeWatch.Step.GiveUpHidden, watch.onSnapshot(30_000, "Just a moment...", 9_000))
        assertTrue(watch.needsPerson)
    }

    @Test
    fun aPageThatNeverShowedACheckGivesUpAfterNineSecondsWithoutNeedingAPerson() {
        val watch = ChallengeWatch()
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(8_000, "", 39))
        assertEquals(ChallengeWatch.Step.GiveUpHidden, watch.onSnapshot(9_000, "", 39))
        assertFalse(watch.needsPerson)
    }

    @Test
    fun aCheckThatAsksForAPersonStopsTheHiddenAttemptAfterTheGrace() {
        val watch = ChallengeWatch()
        watch.onProbe("interactiveBegin", 3_000)
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(4_000, "Just a moment...", 9_000))
        assertEquals(ChallengeWatch.Step.GiveUpHidden, watch.onSnapshot(5_000, "Just a moment...", 9_000))
        assertTrue(watch.needsPerson)
    }

    @Test
    fun aCheckThatFinishesByItselfInsideTheGraceIsNotGivenUpOn() {
        val watch = ChallengeWatch()
        watch.onProbe("interactiveBegin", 3_000)
        watch.onProbe("interactiveEnd", 4_000)
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(6_000, "Just a moment...", 9_000))
    }

    @Test
    fun aNameOutsideTheAllowedSetIsIgnored() {
        val watch = ChallengeWatch()
        watch.onProbe("reject", 100)
        watch.onProbe("rm -rf", 100)
        assertFalse(watch.needsPerson)
    }

    @Test
    fun onceTheBrowserIsShownOnlyItsOwnBackstopEndsTheSolve() {
        val watch = ChallengeWatch()
        watch.onSnapshot(31_000, "Just a moment...", 9_000)
        watch.browserShown(31_000)
        assertEquals(ChallengeWatch.Step.Wait, watch.onSnapshot(200_000, "Just a moment...", 9_000))
        assertEquals(ChallengeWatch.Step.TimedOut, watch.onSnapshot(211_000, "Just a moment...", 9_000))
        assertEquals(ChallengeWatch.Step.Cleared, watch.onSnapshot(212_000, "Home", 5_000))
    }
}
