package moe.boundless.core.model.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

/** The `confirm before exiting` cases of the Flutter `root_shell_behavior_test`, driven with a clock. */
class RootBackPolicyTest {
    private val confirming = RootBackState(confirmExit = true)
    private val plain = RootBackState()

    @Test
    fun `with confirm off back leaves the app at once`() {
        assertEquals(RootBackAction.Exit, RootBackPolicy().onBack(plain, nowMillis = 0))
    }

    @Test
    fun `back leaves from any tab the same way`() {
        // The guard never looks at the tab: Flutter has no walk back to Library before leaving.
        val policy = RootBackPolicy()

        repeat(3) { assertEquals(RootBackAction.Exit, policy.onBack(plain, nowMillis = it * 10L)) }
    }

    @Test
    fun `with confirm on the first back asks and a second within two seconds exits`() {
        val policy = RootBackPolicy()

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 1_000))
        assertEquals(RootBackAction.Exit, policy.onBack(confirming, nowMillis = 2_500))
    }

    @Test
    fun `a second back after two seconds asks again`() {
        val policy = RootBackPolicy()

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 0))
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 2_100))
        assertEquals(RootBackAction.Exit, policy.onBack(confirming, nowMillis = 3_000))
    }

    @Test
    fun `the window ends exactly at two seconds`() {
        val policy = RootBackPolicy()

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 0))
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 2_000))
    }

    @Test
    fun `after leaving was allowed the next back asks again`() {
        val policy = RootBackPolicy()
        policy.onBack(confirming, nowMillis = 0)
        policy.onBack(confirming, nowMillis = 100)

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 200))
    }

    @Test
    fun `a screen that holds back takes the press and nothing is armed`() {
        val policy = RootBackPolicy()
        val selecting = confirming.copy(screenHoldsBack = true)

        assertEquals(RootBackAction.YieldToScreen, policy.onBack(selecting, nowMillis = 0))
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 100))
    }

    @Test
    fun `a screen that holds back takes the press with confirm off too`() {
        assertEquals(RootBackAction.YieldToScreen, RootBackPolicy().onBack(plain.copy(screenHoldsBack = true), nowMillis = 0))
    }

    @Test
    fun `the summoned sidebar closes first`() {
        val policy = RootBackPolicy()

        assertEquals(RootBackAction.CloseSidebar, policy.onBack(confirming.copy(sidebarOpen = true), nowMillis = 0))
        assertEquals(RootBackAction.CloseSidebar, policy.onBack(plain.copy(sidebarOpen = true, screenHoldsBack = true), nowMillis = 0))
    }

    @Test
    fun `closing the sidebar does not start the question`() {
        val policy = RootBackPolicy()
        policy.onBack(confirming.copy(sidebarOpen = true), nowMillis = 0)

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 10))
    }

    @Test
    fun `resetting forgets a waiting question`() {
        val policy = RootBackPolicy()
        policy.onBack(confirming, nowMillis = 0)
        policy.reset()

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 10))
    }

    @Test
    fun `a shorter window can be given`() {
        val policy = RootBackPolicy(windowMillis = 500)

        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 0))
        assertEquals(RootBackAction.AskToConfirm, policy.onBack(confirming, nowMillis = 600))
    }
}
