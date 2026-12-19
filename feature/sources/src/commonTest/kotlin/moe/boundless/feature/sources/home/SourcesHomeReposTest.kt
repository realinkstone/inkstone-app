package moe.boundless.feature.sources.home

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import moe.boundless.core.model.SavedRepo
import moe.boundless.data.testing.testInstalled
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourcesHomeReposTest {
    private suspend fun HomeFixture.savedRepos(): List<SavedRepo> = repos.repos.first()

    private fun HomeFixture.type(url: String) {
        send(SourcesHomeEvent.AddRepoUrlChanged(url))
    }

    /** Asks to add and accepts the terms, the way the reader does. */
    private fun HomeFixture.addAndAccept() {
        send(SourcesHomeEvent.AddRepo)
        send(SourcesHomeEvent.ConfirmAddRepo)
    }

    @Test
    fun `adding with an empty field sets the error and saves nothing`() =
        runHomeTest {
            send(SourcesHomeEvent.AddRepo)

            assertEquals("Enter a repo URL first.", state.addRepoError)
            assertTrue(savedRepos().isEmpty())
            assertNull(state.navRequest)
        }

    @Test
    fun `adding with only spaces is the same as an empty field`() =
        runHomeTest {
            type("   ")
            send(SourcesHomeEvent.AddRepo)

            assertEquals("Enter a repo URL first.", state.addRepoError)
            assertTrue(savedRepos().isEmpty())
        }

    @Test
    fun `adding something that is not a web address sets the error and saves nothing`() =
        runHomeTest {
            type("not a url")
            send(SourcesHomeEvent.AddRepo)

            assertEquals("That doesn't look like a valid URL.", state.addRepoError)
            assertEquals("not a url", state.addRepoUrl)
            assertTrue(savedRepos().isEmpty())
            assertNull(state.navRequest)
        }

    @Test
    fun `a good address is trimmed and stripped of trailing slashes and saved with its host as the name`() =
        runHomeTest {
            type("  https://example.org/repo//  ")
            addAndAccept()

            assertEquals(listOf(SavedRepo("https://example.org/repo", "example.org")), savedRepos())
            assertEquals(listOf(RepoItem("https://example.org/repo", "example.org")), state.repos)
        }

    @Test
    fun `a good address clears the field and the error and opens its catalog`() =
        runHomeTest {
            type("nope")
            send(SourcesHomeEvent.AddRepo)
            assertNotNull(state.addRepoError)

            type("https://example.org/repo")
            addAndAccept()

            assertEquals("", state.addRepoUrl)
            assertNull(state.addRepoError)
            assertEquals(SourcesDestination.RepoCatalog("https://example.org/repo"), state.navRequest?.destination)
        }

    @Test
    fun `an address that is already saved only updates its name and opens its catalog the same way`() =
        runHomeTest(saved = listOf(SavedRepo("https://example.org/repo", "My own name"))) {
            type("https://example.org/repo/")
            addAndAccept()

            assertEquals(listOf(SavedRepo("https://example.org/repo", "example.org")), savedRepos())
            assertEquals(SourcesDestination.RepoCatalog("https://example.org/repo"), state.navRequest?.destination)
        }

    @Test
    fun `a good address waits for the terms and saves nothing yet`() =
        runHomeTest {
            type("https://example.org/repo/")
            send(SourcesHomeEvent.AddRepo)

            assertEquals("https://example.org/repo", state.pendingRepo?.url)
            assertEquals("example.org", state.pendingRepo?.name)
            assertEquals(RepoTerms.statements, state.pendingRepo?.terms)
            assertTrue(savedRepos().isEmpty())
            assertNull(state.navRequest)
            assertEquals("https://example.org/repo/", state.addRepoUrl, "the field keeps what the reader typed")
        }

    @Test
    fun `the terms are three statements and a label`() {
        assertEquals(3, RepoTerms.statements.size)
        assertTrue(RepoTerms.statements.all { it.isNotBlank() })
        assertEquals("Add to Inkstone", RepoTerms.ADD_LABEL)
    }

    @Test
    fun `accepting the terms saves the repository and opens its catalog`() =
        runHomeTest {
            type("https://example.org/repo")
            send(SourcesHomeEvent.AddRepo)
            send(SourcesHomeEvent.ConfirmAddRepo)

            assertNull(state.pendingRepo)
            assertEquals(listOf(SavedRepo("https://example.org/repo", "example.org")), savedRepos())
            assertEquals(SourcesDestination.RepoCatalog("https://example.org/repo"), state.navRequest?.destination)
        }

    @Test
    fun `backing out of the terms saves nothing and keeps the address`() =
        runHomeTest {
            type("https://example.org/repo")
            send(SourcesHomeEvent.AddRepo)
            send(SourcesHomeEvent.CancelAddRepo)

            assertNull(state.pendingRepo)
            assertEquals("https://example.org/repo", state.addRepoUrl)
            assertTrue(savedRepos().isEmpty())
            assertNull(state.navRequest)
        }

    @Test
    fun `accepting with nothing waiting does nothing`() =
        runHomeTest {
            type("https://example.org/repo")
            send(SourcesHomeEvent.ConfirmAddRepo)

            assertTrue(savedRepos().isEmpty())
            assertNull(state.navRequest)
        }

    @Test
    fun `changing the address drops the repository that waited`() =
        runHomeTest {
            type("https://example.org/repo")
            send(SourcesHomeEvent.AddRepo)
            type("https://other.example/repo")

            assertNull(state.pendingRepo)
            send(SourcesHomeEvent.ConfirmAddRepo)
            assertTrue(savedRepos().isEmpty())
        }

    @Test
    fun `a bad address never reaches the terms`() =
        runHomeTest {
            type("not a url")
            send(SourcesHomeEvent.AddRepo)

            assertNull(state.pendingRepo)
            assertNotNull(state.addRepoError)
        }

    @Test
    fun `editing the field echoes the text and clears the error`() =
        runHomeTest {
            send(SourcesHomeEvent.AddRepo)
            assertNotNull(state.addRepoError)

            type("https://exa")

            assertEquals("https://exa", state.addRepoUrl)
            assertNull(state.addRepoError)
        }

    @Test
    fun `a second add while the first is saving is ignored`() =
        runHomeTest {
            gatedRepos.saveGate = CompletableDeferred()
            type("https://example.org/repo")
            viewModel.onEvent(SourcesHomeEvent.AddRepo)
            viewModel.onEvent(SourcesHomeEvent.ConfirmAddRepo)
            viewModel.onEvent(SourcesHomeEvent.AddRepo)
            viewModel.onEvent(SourcesHomeEvent.ConfirmAddRepo)
            settle()

            assertEquals(1, gatedRepos.saves)

            gatedRepos.saveGate?.complete(Unit)
            settle()

            assertEquals(1, savedRepos().size)
            assertNotNull(state.navRequest)
        }

    @Test
    fun `removing a repository forgets the bookmark and leaves what was installed from it`() =
        runHomeTest(
            installed = listOf(testInstalled(id = "ext")),
            saved = listOf(SavedRepo("https://example.com/repo", "Example"), SavedRepo("https://other.example/repo", "Other")),
        ) {
            send(SourcesHomeEvent.RemoveRepo("https://example.com/repo"))

            assertEquals(listOf("https://other.example/repo"), state.repos.map { it.url })
            assertEquals(listOf("ext"), listedIds)
            assertTrue(installer.removals.isEmpty())
        }

    @Test
    fun `opening a repository asks for its catalog`() =
        runHomeTest(saved = listOf(SavedRepo("https://example.com/repo", "Example"))) {
            send(SourcesHomeEvent.OpenRepo("https://example.com/repo"))

            assertEquals(SourcesDestination.RepoCatalog("https://example.com/repo"), state.navRequest?.destination)
        }

    @Test
    fun `opening a source asks for its settings`() =
        runHomeTest(installed = listOf(testInstalled(id = "ext"))) {
            send(SourcesHomeEvent.OpenSettings("ext"))

            assertEquals(SourcesDestination.SourceSettings("ext"), state.navRequest?.destination)
        }

    @Test
    fun `a navigation request clears only for its own id`() =
        runHomeTest(saved = listOf(SavedRepo("https://example.com/repo", "Example"))) {
            send(SourcesHomeEvent.OpenRepo("https://example.com/repo"))
            val id = state.navRequest!!.id

            send(SourcesHomeEvent.NavHandled(id + 1))
            assertEquals(id, state.navRequest?.id)

            send(SourcesHomeEvent.NavHandled(id))
            assertNull(state.navRequest)
        }

    @Test
    fun `asking for the same place twice is two requests`() =
        runHomeTest(saved = listOf(SavedRepo("https://example.com/repo", "Example"))) {
            send(SourcesHomeEvent.OpenRepo("https://example.com/repo"))
            val first = state.navRequest!!.id
            send(SourcesHomeEvent.NavHandled(first))
            send(SourcesHomeEvent.OpenRepo("https://example.com/repo"))

            assertNotEquals(first, state.navRequest?.id)
        }

    @Test
    fun `a handled id from an earlier request does not clear a newer one`() =
        runHomeTest(installed = listOf(testInstalled(id = "ext"))) {
            send(SourcesHomeEvent.OpenSettings("ext"))
            val stale = state.navRequest!!.id
            send(SourcesHomeEvent.OpenSettings("ext"))

            send(SourcesHomeEvent.NavHandled(stale))

            assertNotNull(state.navRequest)
        }
}
