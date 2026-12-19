package moe.boundless.desktop.ui.account

import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.core.network.TransportResponse
import moe.boundless.core.security.SecretStore
import moe.boundless.core.security.desktopSecretStore
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.testing.FakeImageDescrambleGateway
import moe.boundless.desktop.app.desktopModules
import moe.boundless.desktop.app.desktopReportHeader
import moe.boundless.desktop.images.DesktopImageLoader
import moe.boundless.desktop.platform.DesktopPaths
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteRecursively

internal const val AUTH = "https://account.invalid/auth/v1"
internal const val SITE_API = "https://account.invalid/api/app"

/** boundless.moe and its auth server, in memory: the answers the real ones give to a sign in, a refresh, a profile and a sync. */
internal class FakeBoundless {
    val requests = mutableListOf<TransportRequest>()
    var offline = false
    var rateLimited = false
    var accessLife = 3_600L
    var refreshes = 0
    private var issued = 0

    /** The password the account `ann@example.com` has. Anything else is refused as the auth server refuses it. */
    var password = "correct horse"
    var unconfirmed = false

    fun transport(): HttpTransport = FakeHttpTransport { request -> answer(request) }

    private fun answer(request: TransportRequest): Outcome<TransportResponse> {
        requests += request
        if (offline) return FakeHttpTransport.unreachable("Unable to resolve host")
        if (rateLimited) return FakeHttpTransport.ok("<html>Too Many Requests</html>", 429, mapOf("content-type" to "text/html"))
        val url = request.url
        return when {
            url.startsWith("$AUTH/token?grant_type=password") -> {
                grant(request)
            }

            url.startsWith("$AUTH/token?grant_type=refresh_token") -> {
                issue()
            }

            url.startsWith("$AUTH/logout") -> {
                FakeHttpTransport.ok("")
            }

            url == "$SITE_API/resolve-identifier" -> {
                FakeHttpTransport.ok("""{"email":"ann@example.com"}""")
            }

            url == "$SITE_API/me" -> {
                profile(request)
            }

            url.startsWith("$SITE_API/comments") || url.startsWith("$SITE_API/users/") -> {
                commentsRoute(request)
                    ?: FakeHttpTransport.ok("{}")
            }

            url.startsWith("https://account.invalid/rest/v1/") -> {
                FakeHttpTransport.ok("[]")
            }

            else -> {
                FakeHttpTransport.ok("{}")
            }
        }
    }

    /** The comments of the one thread this site holds, as the site writes them. */
    val comments = mutableListOf<String>()
    var commentsLocked = false

    private fun comment(
        id: String,
        parent: String?,
        body: String,
        author: String = "u1",
        name: String = "Ann",
    ): String =
        """{"id":"$id","parentId":${parent?.let { "\"$it\"" } ?: "null"},"depth":${if (parent == null) 0 else 1},"body":"$body",
        |"status":"visible","createdAt":"2026-10-27T10:00:00Z","score":0,"reactions":[],
        |"author":{"id":"$author","username":"${name.lowercase()}","displayName":"$name","avatarUrl":"","verified":false}}
        """.trimMargin()

    /** Puts a comment in the thread, as another reader wrote it. */
    fun addComment(
        id: String,
        body: String,
        parent: String? = null,
        name: String = "Bo",
    ) {
        comments += comment(id, parent, body, author = "u-$name", name = name)
    }

    private fun commentsRoute(request: TransportRequest): Outcome<TransportResponse>? {
        val url = request.url
        val signedIn = request.headers["Authorization"].orEmpty().startsWith("Bearer access-")
        return when {
            url == "$SITE_API/comments/thread" -> {
                FakeHttpTransport.ok("""{"id":"t1","displayTitle":"The Demon King's Friend","medium":"manga","locked":$commentsLocked}""")
            }

            url == "$SITE_API/comments/t1" -> {
                FakeHttpTransport.ok("""{"comments":[${comments.joinToString(",")}]}""")
            }

            url == "$SITE_API/comments" && request.method == "POST" -> {
                if (!signedIn) return FakeHttpTransport.ok("""{"error":"Sign in to comment."}""", 401)
                val body = request.body.orEmpty()
                val text =
                    Regex("\"body\":\"(.*?)\"")
                        .find(body)
                        ?.groupValues
                        ?.get(1)
                        .orEmpty()
                val parent = Regex("\"parentId\":\"(.*?)\"").find(body)?.groupValues?.get(1)
                val made = comment("c${comments.size + 1}", parent, text)
                comments += made
                FakeHttpTransport.ok(made)
            }

            url.startsWith("$SITE_API/comments/") && url.endsWith("/react") -> {
                FakeHttpTransport.ok("""{"reactions":[{"emoji":"❤️","count":1,"reacted":true}]}""")
            }

            url.startsWith("$SITE_API/comments/") || url.startsWith("$SITE_API/users/") -> {
                FakeHttpTransport.ok("{}")
            }

            else -> {
                null
            }
        }
    }

    private fun grant(request: TransportRequest): Outcome<TransportResponse> {
        val body = request.body.orEmpty()
        return when {
            "captcha_token" !in body -> {
                FakeHttpTransport.ok("""{"code":400,"error_code":"captcha_failed","msg":"captcha protection: request disallowed"}""", 400)
            }

            unconfirmed -> {
                FakeHttpTransport.ok("""{"code":400,"error_code":"email_not_confirmed","msg":"Email not confirmed"}""", 400)
            }

            "\"password\":\"$password\"" !in body -> {
                FakeHttpTransport.ok("""{"code":400,"error_code":"invalid_credentials","msg":"Invalid login credentials"}""", 400)
            }

            else -> {
                issue()
            }
        }
    }

    private fun issue(): Outcome<TransportResponse> {
        issued++
        val now = System.currentTimeMillis() / 1_000
        return FakeHttpTransport.ok(
            """{"access_token":"access-$issued","token_type":"bearer","expires_in":$accessLife,"expires_at":${now + accessLife},""" +
                """"refresh_token":"refresh-$issued","user":{"id":"u1","email":"ann@example.com","is_anonymous":false}}""",
        )
    }

    private fun profile(request: TransportRequest): Outcome<TransportResponse> {
        val bearer = request.headers["Authorization"].orEmpty()
        if (!bearer.startsWith("Bearer access-")) return FakeHttpTransport.ok("""{"error":"Unauthorized"}""", 401)
        return FakeHttpTransport.ok(
            """{"user":{"id":"u1","email":"ann@example.com","username":"ann","displayName":"Ann","bio":"Reads on Windows.",
            "role":{"key":"creator","label":"Creator","description":"Makes things"},"tags":[],"verified":true,"accent":"#7c5cff",
            "avatarUrl":"","bannerUrl":null,"patreon":null,"advancedContentUnlocked":false},
            "rank":{"xp":420,"level":7,"progress":{"percent":25.5},"milestone":{"name":"Regular"}},"discordLinked":false}""",
        )
    }
}

/**
 * The object graph of the app over a real folder, with boundless.moe in memory. The secret store is the real one of the desktop (DPAPI
 * on Windows), so a test that closes the graph and starts another over the same folder proves a session outlives a restart.
 */
@OptIn(kotlin.io.path.ExperimentalPathApi::class)
internal class AccountWorld(
    val root: Path = Files.createTempDirectory("boundless-account"),
    val server: FakeBoundless = FakeBoundless(),
    private val extra: List<Module> = emptyList(),
) : AutoCloseable {
    val paths = DesktopPaths(root.resolve("Boundless"))
    lateinit var koin: Koin
        private set
    lateinit var images: DesktopImageLoader
        private set

    init {
        start()
    }

    /** Starts the graph over the folder. Called again after [stop], it is a restart of the app. */
    fun start() {
        listOf(paths.dataDirectory, paths.preferencesDirectory, paths.logsDirectory, paths.cacheDirectory, paths.downloadsDirectory)
            .forEach { Files.createDirectories(it) }
        val secrets: SecretStore = desktopSecretStore(paths.dataDirectory)
        val modules =
            desktopModules(paths, secrets, desktopReportHeader()) +
                module { single<HttpTransport> { server.transport() } } + extra
        koin = koinApplication { modules(modules) }.koin
        images =
            DesktopImageLoader(
                moe.boundless.core.images.PlainImageRequestResolver,
                FakeImageDescrambleGateway(),
                paths.cacheDirectory.resolve("images"),
            )
    }

    /** Closes the graph the way quitting the app does, and leaves the folder as it is. */
    fun stop() {
        images.close()
        koin.close()
    }

    override fun close() {
        stop()
        repeat(TRIES) { attempt ->
            if (runCatching { root.deleteRecursively() }.isSuccess) return
            if (attempt < TRIES - 1) Thread.sleep(WAIT_MILLIS)
        }
    }

    private companion object {
        const val TRIES = 5
        const val WAIT_MILLIS = 200L
    }
}
