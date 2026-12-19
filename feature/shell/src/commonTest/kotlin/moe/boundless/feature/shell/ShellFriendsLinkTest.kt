package moe.boundless.feature.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import moe.boundless.core.common.CommunityHandoffSegment
import moe.boundless.core.model.navigation.AppTab
import moe.boundless.core.model.navigation.NavLayout
import kotlin.test.Test
import kotlin.test.assertEquals

/** `boundless://friends` reaches the Community page on the Friends segment whether or not the tab is shown. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShellFriendsLinkTest {
    @Test
    fun `a hidden Community tab opens the page from More with the friends segment waiting`() =
        runShellTest {
            val shell = started(ShellFixture())
            assertEquals(false, AppTab.Community in shell.state.tabs)

            shell.send(ShellEvent.OpenLink("boundless://friends"))
            advanceUntilIdle()

            assertEquals(ShellDestination.ShowTab(AppTab.More), shell.state.navRequest?.destination)
            val request = shell.state.communityRequest!!
            assertEquals(AppTab.More, shell.state.selected)
            assertEquals(CommunityHandoffSegment.Friends, shell.community.pending.value)
            shell.send(ShellEvent.CommunityHandled(request.id))
            assertEquals(null, shell.state.communityRequest)
        }

    @Test
    fun `a shown Community tab is selected with the friends segment waiting`() =
        runShellTest {
            val shell = started(ShellFixture(NavLayout().withHidden(AppTab.Community, false), isMac = true))

            shell.send(ShellEvent.OpenLink("boundless://friends"))
            advanceUntilIdle()

            assertEquals(ShellDestination.ShowTab(AppTab.Community), shell.state.navRequest?.destination)
            assertEquals(AppTab.Community, shell.state.selected)
            assertEquals(CommunityHandoffSegment.Friends, shell.community.pending.value)
        }
}
