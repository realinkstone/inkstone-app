package moe.boundless.data.testing

import moe.boundless.core.common.Outcome
import moe.boundless.core.images.ImageDescrambleGateway

/** An [ImageDescrambleGateway] that hands the bytes back, or fails with a test's [result]. */
public class FakeImageDescrambleGateway(
    /** Decides each answer from the bytes sent in. Null hands them back unchanged. */
    public var result: ((ByteArray) -> Outcome<ByteArray>)? = null,
) : ImageDescrambleGateway {
    /** How many pictures were sent in. */
    public var calls: Int = 0
        private set

    override suspend fun descramble(
        bytes: ByteArray,
        headers: Map<String, String>,
        recipe: String?,
    ): Outcome<ByteArray> {
        calls += 1
        return result?.invoke(bytes) ?: Outcome.Success(bytes)
    }
}
