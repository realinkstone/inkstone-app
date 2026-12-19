package moe.boundless.data.social

import moe.boundless.core.testing.FakeHttpTransport

internal const val BASE = "https://boundless.moe/api/app"

internal class Rig(
    token: String? = "tok",
    private val answers: (method: String, url: String) -> Pair<Int, String> = { _, _ -> 200 to "{}" },
) {
    val transport =
        FakeHttpTransport { request ->
            val (status, body) = answers(request.method, request.url)
            FakeHttpTransport.ok(body, status)
        }
    val http = CommunityHttp({ token }, transport, "UA/1")
    val last get() = transport.requests.last()
}

internal const val LOOK = """{"pattern":"waves","c0":"#112233","c1":"#445566","frame":"duo","tagStyle":"solid"}"""

internal const val CARD =
    """{"slug":"night","name":"Night Owls","tag":"NITE","look":$LOOK,"mode":"request","listed":true,"roleplay":true,
    "language":"en","members":12,"active":7,"full":false,"seasonRank":2,"medal":"silver"}"""
