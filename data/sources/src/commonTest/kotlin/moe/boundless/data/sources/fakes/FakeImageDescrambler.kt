package moe.boundless.data.sources.fakes

import moe.boundless.core.common.Outcome
import moe.boundless.data.sources.descramble.ImageDescrambler

/** An [ImageDescrambler] that returns [result] and records what it was given. The default returns the bytes untouched. */
internal class FakeImageDescrambler(
    private val result: (ByteArray, Map<String, String>) -> Outcome<ByteArray> = { bytes, _ -> Outcome.Success(bytes) },
) : ImageDescrambler {
    val calls = mutableListOf<Pair<ByteArray, Map<String, String>>>()

    override suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
    ): Outcome<ByteArray> {
        calls += bytes to headers
        return result(bytes, headers)
    }
}
