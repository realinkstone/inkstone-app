package moe.boundless.feature.settings.appearance

import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame

class LookEnvironmentHubTest {
    @Test
    fun `a new hub holds an Android environment with every flag off`() {
        val environment = LookEnvironmentHub().environment.value

        assertEquals(LookEnvironment(platform = LookPlatform.Android), environment)
        assertFalse(environment.systemDark)
        assertFalse(environment.supportsLiquidGlass)
    }

    @Test
    fun `an update replaces the environment`() {
        val hub = LookEnvironmentHub()
        val fed = LookEnvironment(platform = LookPlatform.Ios, systemDark = true, supportsLiquidGlass = true)

        hub.update(fed)

        assertEquals(fed, hub.environment.value)
    }

    @Test
    fun `the hub starts from the environment it was given`() {
        val given = LookEnvironment(platform = LookPlatform.Mac, systemAccentSeed = SEED)

        assertEquals(given, LookEnvironmentHub(given).environment.value)
    }

    @Test
    fun `adopting a platform keeps the rest of the environment`() {
        val hub = LookEnvironmentHub(LookEnvironment(platform = LookPlatform.Android, systemDark = true, lowPower = true))

        hub.adopt(LookPlatform.Mac)

        assertEquals(LookEnvironment(platform = LookPlatform.Mac, systemDark = true, lowPower = true), hub.environment.value)
    }

    @Test
    fun `adopting the platform it already has changes nothing`() {
        val hub = LookEnvironmentHub(LookEnvironment(platform = LookPlatform.Ios))
        val before = hub.environment.value

        hub.adopt(LookPlatform.Ios)

        assertSame(before, hub.environment.value)
    }
}
