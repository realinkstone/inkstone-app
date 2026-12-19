package moe.boundless.kmp.navigation

import moe.boundless.feature.sources.home.SourcesHomeEvent
import moe.boundless.kmp.sources.prefillEventsFor
import moe.boundless.kmp.sources.prefillEventsToSend
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How the Sources page takes the address of a `boundless://addrepo` link: into the add field, once, with the terms asked for, and never added by itself. */
class SourcesEntryTest {
    @Test
    fun `an address from a link fills the add field and asks for the terms`() {
        assertEquals(
            listOf(SourcesHomeEvent.AddRepoUrlChanged("https://boundless.moe/repo"), SourcesHomeEvent.AddRepo),
            prefillEventsFor("https://boundless.moe/repo"),
        )
    }

    @Test
    fun `the page opened from the More hub has nothing to fill`() {
        assertNull(prefillEventsFor(null))
    }

    @Test
    fun `a blank address fills nothing`() {
        assertNull(prefillEventsFor(""))
        assertNull(prefillEventsFor("   "))
    }

    @Test
    fun `the address is sent when it has not been sent yet`() {
        assertEquals(
            listOf(SourcesHomeEvent.AddRepoUrlChanged("https://boundless.moe/repo"), SourcesHomeEvent.AddRepo),
            prefillEventsToSend("https://boundless.moe/repo", alreadySent = false),
        )
    }

    @Test
    fun `the address is not sent again once it was sent`() {
        assertNull(prefillEventsToSend("https://boundless.moe/repo", alreadySent = true))
    }

    @Test
    fun `a page with nothing to fill sends nothing whether or not it sent before`() {
        assertNull(prefillEventsToSend(null, alreadySent = false))
        assertNull(prefillEventsToSend("  ", alreadySent = false))
        assertNull(prefillEventsToSend(null, alreadySent = true))
    }

    @Test
    fun `a return from the catalog does not fill the cleared field again`() {
        // The saved flag in the route: set when the address goes out, restored when a page pushed over this one is popped.
        var sentFlag = false
        val sent = mutableListOf<SourcesHomeEvent>()

        fun effectRuns() {
            prefillEventsToSend("https://boundless.moe/repo", sentFlag)?.let { events ->
                sentFlag = true
                sent += events
            }
        }

        effectRuns()
        // The reader taps Add, the catalog covers the page and is popped: the effect runs again with the flag restored.
        effectRuns()
        effectRuns()

        assertEquals(
            listOf<SourcesHomeEvent>(SourcesHomeEvent.AddRepoUrlChanged("https://boundless.moe/repo"), SourcesHomeEvent.AddRepo),
            sent,
        )
    }

    @Test
    fun `the route keeps the sent flag in saved state so a covered page keeps it`() {
        // The NavHost composes only the front destination, so a plain remember would start over each time a page covers this one.
        // No Compose test runner here, so this reads the route as a Gradle unit test runs in the module directory.
        val route = File("src/main/kotlin/moe/boundless/kmp/sources/SourcesRoute.kt").readText()
        val code = route.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("(?m)//.*$"), "")

        assertTrue("prefillSent by rememberSaveable" in code, "the sent flag must be saved")
        assertTrue("OnceGuard" !in code, "a remembered guard is lost when a page covers the Sources page")
    }

    @Test
    fun `a link asks for the terms and never accepts them`() {
        val events = prefillEventsFor("https://boundless.moe/repo")!!

        assertTrue(events.any { it == SourcesHomeEvent.AddRepo })
        assertTrue(events.none { it == SourcesHomeEvent.ConfirmAddRepo }, "only the reader accepts the terms")
    }
}
