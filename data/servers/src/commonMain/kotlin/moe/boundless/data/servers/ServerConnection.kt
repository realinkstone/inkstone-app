package moe.boundless.data.servers

import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.network.HttpTransport
import moe.boundless.core.network.TransportRequest
import moe.boundless.data.servers.kavita.KavitaApi
import moe.boundless.data.servers.kavita.KavitaSessions
import moe.boundless.data.servers.komga.KomgaApi
import moe.boundless.data.servers.opds.OpdsApi

/** How a test of a server ended. */
public sealed interface ServerTestResult {
    /** The server answered and the login works. [plainRemote] asks the screen to warn: plain http outside the reader's own network. */
    public data class Connected(
        val libraries: List<ServerLibrary>,
        val plainRemote: Boolean,
        /** The name an OPDS catalog gave itself, shown beside what was found. Null for the other kinds. */
        val catalogTitle: String? = null,
    ) : ServerTestResult

    /**
     * The certificate could not be validated. The screen shows it and asks whether to trust it, then tests again with its
     * [PresentedCertificate.sha256] pinned.
     */
    public data class UntrustedCertificate(
        val certificate: PresentedCertificate,
    ) : ServerTestResult

    /** [authRefused] is true for a 401 or 403, so a screen can point at the login fields. [message] is a sentence to show. */
    public data class Failed(
        val message: String,
        val authRefused: Boolean,
    ) : ServerTestResult
}

/** Tries a server before it is saved. */
public class ServerConnectionTester internal constructor(
    private val make: (TlsMode) -> io.ktor.client.HttpClient = ::createServerClient,
) {
    public constructor() : this(::createServerClient)

    /** Signs in to [draft] with [secret] and lists its libraries (Komga, Kavita) or the sections of its catalog (OPDS). */
    public suspend fun test(
        draft: ServerDraft,
        secret: String,
    ): ServerTestResult {
        val parsed = ServerAddress.parse(draft.baseUrl)
        val valid =
            when (parsed) {
                is ServerAddressResult.Invalid -> return ServerTestResult.Failed(parsed.message, authRefused = false)
                is ServerAddressResult.Valid -> parsed
            }
        if (draft.authKind != ServerAuthKind.None && secret.isBlank()) {
            return ServerTestResult.Failed("Enter the login for your server.", authRefused = true)
        }
        val pin = draft.pinnedCertSha256
        val transport = ServerTransport(make(if (pin == null) TlsMode.System else TlsMode.Pinned(pin)), pinned = pin != null)
        val login = ServerLogin(draft.authKind, draft.username, secret)
        return when (val answer = find(draft.kind, valid.baseUrl, transport, login)) {
            is Outcome.Success -> {
                ServerTestResult.Connected(answer.value.first, valid.plainRemote, answer.value.second)
            }

            is Outcome.Failure -> {
                val error = answer.error
                if (error is AppError.Network && error.message == CERTIFICATE_NOT_TRUSTED && pin == null) {
                    probe(valid.baseUrl) ?: ServerTestResult.Failed(error.message, authRefused = false)
                } else {
                    ServerTestResult.Failed(
                        error.message,
                        authRefused =
                            error is AppError.Http && (error.status == 401 || error.status == 403),
                    )
                }
            }
        }
    }

    // What the server lists for the reader to browse, and the catalog's own name when it has one.
    private suspend fun find(
        kind: ServerKind,
        baseUrl: String,
        transport: HttpTransport,
        login: ServerLogin,
    ): Outcome<Pair<List<ServerLibrary>, String?>> =
        when (kind) {
            ServerKind.Komga -> {
                when (val answer = KomgaApi(baseUrl, transport) { login }.libraries()) {
                    is Outcome.Success -> Outcome.Success(answer.value.map { ServerLibrary(it.id, it.name) } to null)
                    is Outcome.Failure -> answer
                }
            }

            ServerKind.Kavita -> {
                when (val answer = KavitaApi("test", baseUrl, transport, KavitaSessions()) { login }.libraries()) {
                    is Outcome.Success -> Outcome.Success(answer.value.map { ServerLibrary(it.id.toString(), it.name) } to null)
                    is Outcome.Failure -> answer
                }
            }

            ServerKind.Opds -> {
                when (val answer = OpdsApi(baseUrl, transport) { login }.root()) {
                    is Outcome.Failure -> {
                        answer
                    }

                    is Outcome.Success -> {
                        val sections =
                            answer.value.entries
                                .filter { !it.isBook }
                                .mapNotNull { entry ->
                                    entry.navigation?.let { entry to it }
                                }.take(MAX_SECTIONS)
                        Outcome.Success(
                            sections.map { (entry, link) -> ServerLibrary(link.href, entry.title.ifBlank { link.title.orEmpty() }) } to
                                answer.value.title.ifBlank { "OPDS" },
                        )
                    }
                }
            }
        }

    // Reads the certificate the server presents, with a request that carries no login at all.
    private suspend fun probe(baseUrl: String): ServerTestResult? {
        var seen: PresentedCertificate? = null
        val transport = ServerTransport(make(TlsMode.Capture { seen = it }))
        transport.execute(
            TransportRequest(
                "GET",
                baseUrl,
                mapOf("User-Agent" to "Boundless"),
                timeoutMillis = PROBE_TIMEOUT_MILLIS,
                maxBodyBytes = PROBE_CAP,
            ),
        )
        return seen?.let { ServerTestResult.UntrustedCertificate(it) }
    }

    private companion object {
        const val PROBE_TIMEOUT_MILLIS = 20_000L
        const val PROBE_CAP = 64L * 1024
        const val MAX_SECTIONS = 40
    }
}

/** A fingerprint as the reader compares it: pairs of capitals joined by colons. */
public fun formatFingerprint(sha256: String): String = sha256.uppercase().chunked(2).joinToString(":")
