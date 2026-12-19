package moe.boundless.desktop.resilience

import java.io.File
import java.nio.file.Files
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RenderModeTest {
    private fun decide(
        args: List<String> = emptyList(),
        env: Map<String, String> = emptyMap(),
        setting: RenderSetting = RenderSetting(),
        died: Boolean = false,
    ) = RenderMode.decide(args, env, setting, died)

    @Test
    fun `a clean start with no request draws with the graphics card`() {
        assertEquals(RenderDecision(false, RenderReason.Off), decide())
    }

    @Test
    fun `the flag, the environment, the setting and a crash each turn compatibility mode on`() {
        assertEquals(RenderReason.Flag, decide(args = listOf("--safe-render")).reason)
        assertEquals(RenderReason.Environment, decide(env = mapOf("BOUNDLESS_RENDER" to "software")).reason)
        assertEquals(RenderReason.Environment, decide(env = mapOf("BOUNDLESS_RENDER" to " Software ")).reason)
        assertEquals(RenderReason.Setting, decide(setting = RenderSetting(RenderPreference.Compatibility)).reason)
        assertEquals(RenderReason.AfterCrash, decide(died = true).reason)
        assertEquals(RenderReason.AfterCrash, decide(setting = RenderSetting(afterCrash = true)).reason)
    }

    @Test
    fun `an environment value that is not software leaves the choice alone`() {
        assertFalse(decide(env = mapOf("BOUNDLESS_RENDER" to "auto")).compatibility)
        assertFalse(decide(env = mapOf("BOUNDLESS_RENDER" to "")).compatibility)
    }

    @Test
    fun `the flag wins over the environment and the setting`() {
        val decision =
            decide(
                args = listOf("--safe-render"),
                env = mapOf("BOUNDLESS_RENDER" to "software"),
                setting = RenderSetting(RenderPreference.Compatibility),
                died = true,
            )
        assertEquals(RenderReason.Flag, decision.reason)
    }

    @Test
    fun `apply sets the skiko property only in compatibility mode`() {
        val on = Properties()
        RenderMode.apply(RenderDecision(true, RenderReason.Flag), on)
        assertEquals("SOFTWARE_COMPAT", on.getProperty("skiko.renderApi"))

        val off = Properties()
        RenderMode.apply(RenderDecision(false, RenderReason.Off), off)
        assertNull(off.getProperty("skiko.renderApi"))
    }

    @Test
    fun `a crash with the graphics card turns the fallback on and a crash in compatibility mode does not`() {
        val after = decide(died = true)
        assertTrue(RenderMode.afterStart(after, RenderSetting(), previousRunDied = true).afterCrash)

        val already = decide(setting = RenderSetting(RenderPreference.Compatibility), died = true)
        assertFalse(RenderMode.afterStart(already, RenderSetting(RenderPreference.Compatibility), previousRunDied = true).afterCrash)
    }

    @Test
    fun `the setting survives a restart and an unreadable file reads as automatic`() {
        val directory = Files.createTempDirectory("render")
        val file = directory.resolve("render.properties")
        val store = RenderSettingStore(file)
        assertEquals(RenderSetting(), store.read())

        assertTrue(store.write(RenderSetting(RenderPreference.Compatibility, afterCrash = true)))
        assertEquals(RenderSetting(RenderPreference.Compatibility, afterCrash = true), store.read())

        Files.write(file, byteArrayOf(0x5c, 0x75, 0x31, 0x32))
        assertEquals(RenderSetting(), store.read())
    }

    @Test
    fun `skiko picks the software API in a fresh process once the mode is applied`() {
        assertEquals("SOFTWARE_COMPAT", probe("compat"))
        val automatic = probe("auto")
        assertTrue(automatic != "SOFTWARE_COMPAT", "automatic leaves Skiko's own choice, got $automatic")
    }

    private fun probe(mode: String): String {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val builder =
            ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "moe.boundless.desktop.resilience.RenderProbe", mode)
                .redirectErrorStream(true)
        builder.environment().remove("SKIKO_RENDER_API")
        val process = builder.start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS), "the probe finished")
        return output.lineSequence().first { it.startsWith("API=") }.removePrefix("API=")
    }
}
