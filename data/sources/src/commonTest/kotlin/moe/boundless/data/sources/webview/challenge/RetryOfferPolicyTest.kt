package moe.boundless.data.sources.webview.challenge

import moe.boundless.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

/** Port of `retry_offer_policy_test.dart`, plus the edges the Dart tests did not pin. */
class RetryOfferPolicyTest {
    private val clock = FakeClock()
    private val policy = RetryOfferPolicy(cooldown = 3.minutes, clock = clock)

    @Test
    fun `offers once per site then again after the cooldown`() {
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
        assertFalse(policy.shouldOffer("https://a.example", appVisible = true))
        clock.advance(2.minutes)
        assertFalse(policy.shouldOffer("https://a.example", appVisible = true))
        clock.advance(2.minutes)
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `another site is offered on its own clock`() {
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
        assertTrue(policy.shouldOffer("https://b.example", appVisible = true))
    }

    @Test
    fun `never while the app is in the background and that costs nothing`() {
        assertFalse(policy.shouldOffer("https://a.example", appVisible = false))
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `an offer is allowed again at exactly the cooldown`() {
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))

        clock.advance(3.minutes - 1.milliseconds)
        assertFalse(policy.shouldOffer("https://a.example", appVisible = true))

        clock.advance(1.milliseconds)
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `an offer refused in the background does not start the cooldown`() {
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
        clock.advance(2.minutes)

        assertFalse(policy.shouldOffer("https://a.example", appVisible = false))
        clock.advance(2.minutes)

        // Four minutes since the real offer: a background refusal in between moved nothing.
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `an offer refused for the cooldown does not extend it`() {
        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
        clock.advance(2.minutes)
        assertFalse(policy.shouldOffer("https://a.example", appVisible = true))
        clock.advance(1.minutes)

        assertTrue(policy.shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `the public policy offers a site that was never offered`() {
        assertTrue(RetryOfferPolicy().shouldOffer("https://a.example", appVisible = true))
    }

    @Test
    fun `the public policy does not offer twice in a row`() {
        val real = RetryOfferPolicy()

        assertTrue(real.shouldOffer("https://a.example", appVisible = true))
        assertFalse(real.shouldOffer("https://a.example", appVisible = true))
    }
}
