package moe.boundless.feature.tracking

import kotlinx.coroutines.test.runTest
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.tracking.TrackerId
import moe.boundless.data.tracking.TrackerAuthChallenge
import moe.boundless.data.tracking.TrackerCallback
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class HardcoverSignInTest {
    private fun rig(scope: kotlinx.coroutines.CoroutineScope) =
        Rig(scope, kinds = listOf(TrackerId.Hardcover)).also {
            it.adapter(TrackerId.Hardcover).challenge =
                TrackerAuthChallenge("https://hardcover.app/oauth2/authorize", verifier = "v", state = "good")
            it.adapter(TrackerId.Hardcover).exchange = Outcome.Success(signIn())
        }

    @Test
    fun `a Hardcover redirect with the wrong state or issuer is refused and the pending sign in is spent`() =
        runTest {
            val rig = rig(this)
            rig.service.load()
            rig.service.begin(TrackerId.Hardcover)

            val bad = rig.service.complete(TrackerCallback(TrackerId.Hardcover, "c", null, "evil", null))
            assertTrue((bad as Outcome.Failure).error.message.contains("Hardcover sign-in could not be verified"))
            assertTrue(rig.secrets.values.isEmpty())

            rig.service.begin(TrackerId.Hardcover)
            val wrongIssuer = rig.service.complete(TrackerCallback(TrackerId.Hardcover, "c", null, "good", "https://mangabaka.org/auth"))
            assertIs<Outcome.Failure>(wrongIssuer)
        }

    @Test
    fun `a Hardcover redirect from Hardcover connects the account`() =
        runTest {
            val rig = rig(this)
            rig.service.load()
            rig.service.begin(TrackerId.Hardcover)

            val ok = rig.service.complete(TrackerCallback(TrackerId.Hardcover, "c", null, "good", "https://api.hardcover.app"))

            assertIs<Outcome.Success<Unit>>(ok)
            assertTrue(TrackerId.Hardcover in rig.service.state.value.connections)
        }
}
