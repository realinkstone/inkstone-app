package moe.boundless.data.sources.install

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.AppError
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SourceListing
import moe.boundless.core.testing.FakeHttpTransport
import moe.boundless.data.sources.fakes.sourceListing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Port of `downloadSourceCode`: the address, the digest over the raw bytes, and the failures the reader hears. */
class SourceDownloaderTest {
    private fun downloader(transport: FakeHttpTransport) = SourceDownloader(transport)

    private fun serving(
        body: ByteArray,
        status: Int = 200,
    ) = FakeHttpTransport { FakeHttpTransport.bytes(body, status) }

    private fun listing(
        sha256: String? = null,
        id: String = "ext",
    ): SourceListing = sourceListing(id = id, name = "Some Source", sha256 = sha256)

    private suspend fun SourceDownloader.fetch(listing: SourceListing) = download(REPO, listing)

    @Test
    fun `a listing without a digest downloads the bare bundle address`() =
        runTest {
            val transport = serving("code".encodeToByteArray())

            val result = downloader(transport).fetch(listing())

            assertEquals(Outcome.Success("code"), result)
            assertEquals("$REPO/ext/index.js", transport.requests.single().url)
        }

    @Test
    fun `a listing with a digest asks for the bundle by that digest`() =
        runTest {
            val digest = digestOf("code")
            val transport = serving("code".encodeToByteArray())

            downloader(transport).fetch(listing(sha256 = digest))

            assertEquals("$REPO/ext/index.js?v=$digest", transport.requests.single().url)
        }

    @Test
    fun `a digest with characters outside the unreserved set is percent encoded`() {
        assertEquals("a%2Bb%2Fc%3D+d~e-f_g.h", encodeQueryComponent("a+b/c= d~e-f_g.h"))
        assertEquals("%C3%A9%E2%82%AC", encodeQueryComponent("é€"))
    }

    @Test
    fun `a trailing slash on the repository does not double up`() =
        runTest {
            val transport = serving("code".encodeToByteArray())

            downloader(transport).download("$REPO///", listing())

            assertEquals("$REPO/ext/index.js", transport.requests.single().url)
        }

    @Test
    fun `no response is a network failure naming the source`() =
        runTest {
            val transport = FakeHttpTransport { FakeHttpTransport.unreachable() }

            val result = downloader(transport).fetch(listing())

            assertEquals(
                Outcome.Failure(AppError.Network("Could not download \"Some Source\". Check your connection and try again.")),
                result,
            )
        }

    @Test
    fun `a status other than 200 is an http failure with its status`() =
        runTest {
            val result = downloader(serving("nope".encodeToByteArray(), status = 503)).fetch(listing())

            assertEquals(Outcome.Failure(AppError.Http(503, "Download of \"Some Source\" returned HTTP 503.")), result)
        }

    @Test
    fun `the digest is taken over the raw bytes of a file with non ascii text`() =
        runTest {
            val code = "module.exports = { name: 'café ü 漫画' };"

            val result = downloader(serving(code.encodeToByteArray())).fetch(listing(sha256 = digestOf(code)))

            assertEquals(Outcome.Success(code), result)
        }

    @Test
    fun `the digest compares ignoring case`() =
        runTest {
            val result = downloader(serving("code".encodeToByteArray())).fetch(listing(sha256 = digestOf("code").uppercase()))

            assertEquals(Outcome.Success("code"), result)
        }

    @Test
    fun `a digest that does not match is a parse failure with the tamper warning and no code`() =
        runTest {
            val result = downloader(serving("code".encodeToByteArray())).fetch(listing(sha256 = digestOf("other")))

            val error = assertIs<AppError.Parse>(assertIs<Outcome.Failure>(result).error)
            assertEquals(
                "This source's code doesn't match what the repository published. This can mean a corrupted download or a " +
                    "tampered bundle, so try again, and if it keeps happening, treat this source as untrustworthy.",
                error.message,
            )
        }

    @Test
    fun `bytes that are not valid utf8 are refused instead of being stored damaged`() =
        runTest {
            val broken = byteArrayOf(0x6D, 0x6F, 0xC3.toByte(), 0x28)

            val result = downloader(serving(broken)).fetch(listing())

            assertEquals(
                Outcome.Failure(AppError.Parse("The download of \"Some Source\" is not valid text.")),
                result,
            )
        }

    @Test
    fun `an empty or invalid repository address makes no request`() =
        runTest {
            val transport = serving("code".encodeToByteArray())

            assertEquals(
                Outcome.Failure(AppError.InvalidInput("Enter a repo URL first.")),
                downloader(transport).download(" / ", listing()),
            )
            assertEquals(
                Outcome.Failure(AppError.InvalidInput("That doesn't look like a valid URL.")),
                downloader(transport).download("example.com/repo", listing()),
            )
            assertEquals(emptyList(), transport.requests)
        }

    @Test
    fun `the request is a plain get with the repository timeout`() =
        runTest {
            val transport = serving("code".encodeToByteArray())

            downloader(transport).fetch(listing())

            val request = transport.requests.single()
            assertEquals("GET", request.method)
            assertEquals(15_000L, request.timeoutMillis)
            assertEquals(null, request.body)
            assertEquals(emptyMap(), request.headers)
        }
}
