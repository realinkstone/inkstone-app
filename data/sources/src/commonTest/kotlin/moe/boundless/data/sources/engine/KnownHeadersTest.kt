package moe.boundless.data.sources.engine

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KnownHeadersTest {
    @Test
    fun `an auth header is kept for its origin`() =
        runTest {
            val known = KnownHeaders()

            known.record("https://a.example", mapOf("Authorization" to "Basic abc"))

            assertEquals(mapOf("Authorization" to "Basic abc"), known.forOrigin("https://a.example"))
            assertNull(known.forOrigin("https://b.example"))
        }

    @Test
    fun `headers that describe the request shape are not kept in any case`() =
        runTest {
            val known = KnownHeaders()

            known.record(
                "https://a.example",
                mapOf("Accept" to "application/json", "content-type" to "application/json", "Authorization" to "Basic abc"),
            )

            assertEquals(mapOf("Authorization" to "Basic abc"), known.forOrigin("https://a.example"))
        }

    @Test
    fun `a request with only shape headers records nothing and keeps the earlier entry`() =
        runTest {
            val known = KnownHeaders()
            known.record("https://a.example", mapOf("Authorization" to "Basic abc"))

            known.record("https://a.example", mapOf("Accept" to "image/*"))

            assertEquals(mapOf("Authorization" to "Basic abc"), known.forOrigin("https://a.example"))
        }
}
