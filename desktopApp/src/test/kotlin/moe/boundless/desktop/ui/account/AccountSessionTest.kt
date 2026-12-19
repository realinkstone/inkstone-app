package moe.boundless.desktop.ui.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.security.SecretStore
import moe.boundless.data.account.AccountRepository
import moe.boundless.data.account.AccountState
import moe.boundless.data.account.sync.LibrarySync
import moe.boundless.data.account.sync.SyncAction
import moe.boundless.desktop.app.AccountStartup
import moe.boundless.desktop.platform.HostOs
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The account over the real graph of the desktop app, the real secret store (DPAPI on Windows) and boundless.moe in memory: a
 * sign in, a restart, a refresh and a sync, as the app does them, and what is left in the folder afterwards.
 */
class AccountSessionTest {
    private companion object {
        const val KEY_BYTES = 32L
    }

    private fun accounts(world: AccountWorld): AccountRepository = world.koin.get()

    private fun secretsFile(world: AccountWorld) =
        world.paths.dataDirectory
            .resolve("secrets")
            .resolve("v1.bin")

    @Test
    fun `a sign in with the token of the check keeps the session and a restart finds it`() =
        runBlocking {
            AccountWorld().use { world ->
                val first = accounts(world)
                first.restore()
                assertEquals(AccountState.SignedOut, first.state.value)

                val result = first.signIn("ann@example.com", "correct horse", "P1_token")

                assertEquals(Outcome.Success(Unit), result)
                assertTrue(first.signedIn.value)
                world.stop()
                world.start()
                val second = accounts(world)
                assertEquals(AccountState.Loading, second.state.value)
                second.restore()
                val restored = assertIs<AccountState.SignedIn>(second.state.value)
                assertEquals("ann@example.com", restored.session.email)
                assertTrue(second.signedIn.value)
            }
        }

    @Test
    fun `the tokens are sealed in the folder and never written as text`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()
                repository.signIn("ann@example.com", "correct horse", "P1_token")

                val sealed = Files.readAllBytes(secretsFile(world)).decodeToString(throwOnInvalidSequence = false)
                assertFalse("access-1" in sealed, "the access token is in the secrets file")
                assertFalse("refresh-1" in sealed, "the refresh token is in the secrets file")
                assertFalse("ann@example.com" in sealed, "the email is in the secrets file")
                // The key is wrapped by DPAPI on Windows, so its file is larger than the 32 bytes of the key itself.
                val key =
                    world.paths.dataDirectory
                        .resolve("secrets")
                        .resolve("key.bin")
                assertTrue(Files.exists(key), "no key file")
                if (HostOs.current == HostOs.Windows) assertTrue(Files.size(key) > KEY_BYTES, "the key file is not a wrapped key")
                // The password goes to the auth server and to nothing else.
                assertTrue(world.server.requests.none { "correct horse" in it.url })
            }
        }

    @Test
    fun `a username is turned into its email before the password is sent`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()

                val result = repository.signIn("ann", "correct horse", "P1_token")

                assertEquals(Outcome.Success(Unit), result)
                val grant = world.server.requests.first { "grant_type=password" in it.url }
                assertTrue("\"email\":\"ann@example.com\"" in grant.body.orEmpty())
                assertTrue("\"captcha_token\":\"P1_token\"" in grant.body.orEmpty())
            }
        }

    @Test
    fun `a wrong password leaves nobody signed in and nothing stored`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()

                val result = repository.signIn("ann@example.com", "wrong", "P1_token")

                val failure = assertIs<Outcome.Failure>(result)
                assertFalse(repository.signedIn.value)
                assertEquals(Outcome.Success<String?>(null), world.koin.get<SecretStore>().get("account.session"))
            }
        }

    @Test
    fun `an address that is not confirmed is told apart`() =
        runBlocking {
            AccountWorld().use { world ->
                world.server.unconfirmed = true
                val repository = accounts(world)
                repository.restore()

                val failure = assertIs<Outcome.Failure>(repository.signIn("ann@example.com", "correct horse", "P1_token"))
            }
        }

    @Test
    fun `offline and rate limited are told apart from a refusal`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()
                world.server.offline = true
                val offline = assertIs<Outcome.Failure>(repository.signIn("ann@example.com", "correct horse", "P1_token"))
                assertIs<AppError.Network>(offline.error)

                world.server.offline = false
                world.server.rateLimited = true
                val limited = assertIs<Outcome.Failure>(repository.signIn("ann@example.com", "correct horse", "P1_token"))
                assertFalse(repository.signedIn.value)
            }
        }

    @Test
    fun `a token about to end is traded for a new one, which is the one a restart finds`() =
        runBlocking {
            AccountWorld().use { world ->
                // Thirty seconds of life is inside the minute in which the repository renews.
                world.server.accessLife = 30
                val repository = accounts(world)
                repository.restore()
                repository.signIn("ann@example.com", "correct horse", "P1_token")

                val token = repository.accessToken()

                assertEquals("access-2", token)
                val refresh = world.server.requests.last { "grant_type=refresh_token" in it.url }
                assertTrue("\"refresh_token\":\"refresh-1\"" in refresh.body.orEmpty())
                world.stop()
                world.start()
                val restarted = accounts(world)
                restarted.restore()
                world.server.accessLife = 3_600
                restarted.accessToken()
                val again = world.server.requests.last { "grant_type=refresh_token" in it.url }
                assertTrue("\"refresh_token\":\"refresh-2\"" in again.body.orEmpty(), "the restart did not find the renewed session")
            }
        }

    @Test
    fun `a sync reads and writes through the shared holder with the token of the session`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()
                repository.signIn("ann@example.com", "correct horse", "P1_token")

                val pulled = world.koin.get<LibrarySync>().run(SyncAction.PullMerge)
                val pushed = world.koin.get<LibrarySync>().run(SyncAction.PushMerge)

                assertIs<Outcome.Success<*>>(pulled)
                assertIs<Outcome.Success<*>>(pushed)
                val cloud = world.server.requests.filter { it.url.startsWith("https://account.invalid/rest/v1/") }
                assertTrue(cloud.isNotEmpty(), "no request reached the cloud")
                assertTrue(cloud.all { it.headers["Authorization"] == "Bearer access-1" })
            }
        }

    @Test
    fun `a sync without a session is refused and sends nothing`() =
        runBlocking {
            AccountWorld().use { world ->
                accounts(world).restore()

                val result = world.koin.get<LibrarySync>().run(SyncAction.PullMerge)

                assertIs<Outcome.Failure>(result)
                assertTrue(world.server.requests.none { it.url.contains("/rest/v1/") })
            }
        }

    @Test
    fun `signing out clears the folder of the session and tells the server`() =
        runBlocking {
            AccountWorld().use { world ->
                val repository = accounts(world)
                repository.restore()
                repository.signIn("ann@example.com", "correct horse", "P1_token")

                repository.signOut()

                assertEquals(AccountState.SignedOut, repository.state.value)
                assertTrue(world.server.requests.any { it.url.startsWith("$AUTH/logout") })
                // The stored session is gone, so a restart would find nobody.
                assertEquals(Outcome.Success<String?>(null), world.koin.get<SecretStore>().get("account.session"))
            }
        }

    @Test
    fun `the launch reads the stored session before any page is opened`() =
        runBlocking {
            AccountWorld().use { world ->
                accounts(world).also { it.restore() }.signIn("ann@example.com", "correct horse", "P1_token")
                world.stop()
                world.start()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                val startup = AccountStartup(world.koin, scope)
                try {
                    startup.start()

                    val state = withTimeout(20.seconds) { accounts(world).state.first { it !is AccountState.Loading } }

                    assertIs<AccountState.SignedIn>(state)
                    Unit
                } finally {
                    startup.stop()
                    scope.cancel()
                }
            }
        }
}
