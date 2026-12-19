package moe.boundless.desktop.resilience

import java.nio.file.Files
import java.nio.file.Path
import java.util.Properties

/** What the person chose for drawing: the graphics card when it works, or the processor only. */
internal enum class RenderPreference { Automatic, Compatibility }

/** Why compatibility mode is on, in the order the sources are asked. */
internal enum class RenderReason { Off, Flag, Environment, Setting, AfterCrash }

/** Whether this run draws with the processor only, and what asked for it. */
internal data class RenderDecision(
    val compatibility: Boolean,
    val reason: RenderReason,
)

/**
 * What is kept between runs. [afterCrash] is set when the app died with the graphics card in use: it stays until the person picks
 * Automatic again, so a PC whose driver crashes the app does not crash it on every start.
 */
internal data class RenderSetting(
    val preference: RenderPreference = RenderPreference.Automatic,
    val afterCrash: Boolean = false,
)

/** The rendering setting as a small file in the data folder, read before any window or any Skiko class exists. */
internal class RenderSettingStore(
    private val file: Path,
) {
    fun read(): RenderSetting =
        runCatching {
            val text = Properties().apply { Files.newBufferedReader(file).use { load(it) } }
            RenderSetting(
                preference =
                    if (text.getProperty(PREFERENCE).equals(COMPATIBILITY, ignoreCase = true)) {
                        RenderPreference.Compatibility
                    } else {
                        RenderPreference.Automatic
                    },
                afterCrash = text.getProperty(AFTER_CRASH).toBoolean(),
            )
        }.getOrDefault(RenderSetting())

    /** False when the file could not be written. */
    fun write(setting: RenderSetting): Boolean =
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            val text =
                Properties().apply {
                    setProperty(PREFERENCE, if (setting.preference == RenderPreference.Compatibility) COMPATIBILITY else "automatic")
                    setProperty(AFTER_CRASH, setting.afterCrash.toString())
                }
            Files.newBufferedWriter(file).use { text.store(it, null) }
        }.isSuccess

    private companion object {
        const val PREFERENCE = "preference"
        const val AFTER_CRASH = "afterCrash"
        const val COMPATIBILITY = "compatibility"
    }
}

/**
 * The choice between the graphics card and compatibility mode, and the one place that tells Skiko. Compatibility mode is Skiko's
 * `SOFTWARE_COMPAT` render API: the page is drawn by the processor into an ordinary Java image, so no graphics driver, Direct3D or
 * OpenGL call is made. Skiko reads `SKIKO_RENDER_API` from the environment first and the `skiko.renderApi` property second, once, when
 * its first class loads, so [apply] must run before any window exists.
 */
internal object RenderMode {
    /** The command line flag that starts one run in compatibility mode. */
    const val FLAG = "--safe-render"

    /** The environment variable; `software` starts compatibility mode, and anything else leaves the choice to the setting. */
    const val ENVIRONMENT = "BOUNDLESS_RENDER"

    /** The system property Skiko reads its render API from. */
    const val SKIKO_PROPERTY = "skiko.renderApi"

    /** The value of [SKIKO_PROPERTY] for compatibility mode. */
    const val COMPATIBILITY_API = "SOFTWARE_COMPAT"

    private val softwareWords = setOf("software", "compat", "compatibility", "safe", "cpu")

    /**
     * Whether this run uses compatibility mode. The flag wins, then the environment, then the person's setting, then the crash of
     * the last run ([previousRunDied]) or the one before that ([RenderSetting.afterCrash]).
     */
    fun decide(
        args: List<String>,
        env: Map<String, String>,
        setting: RenderSetting,
        previousRunDied: Boolean,
    ): RenderDecision =
        when {
            FLAG in args -> RenderDecision(true, RenderReason.Flag)
            env[ENVIRONMENT]?.trim()?.lowercase() in softwareWords -> RenderDecision(true, RenderReason.Environment)
            setting.preference == RenderPreference.Compatibility -> RenderDecision(true, RenderReason.Setting)
            setting.afterCrash || previousRunDied -> RenderDecision(true, RenderReason.AfterCrash)
            else -> RenderDecision(false, RenderReason.Off)
        }

    /** Tells Skiko to draw with the processor when [decision] says so. Call it before the first window. */
    fun apply(
        decision: RenderDecision,
        properties: Properties = System.getProperties(),
    ) {
        if (decision.compatibility) properties.setProperty(SKIKO_PROPERTY, COMPATIBILITY_API)
    }

    /** The setting to keep after this start: a crash with the graphics card in use turns the fallback on. */
    fun afterStart(
        decision: RenderDecision,
        setting: RenderSetting,
        previousRunDied: Boolean,
    ): RenderSetting =
        if (previousRunDied && decision.reason == RenderReason.AfterCrash && !setting.afterCrash) {
            setting.copy(afterCrash = true)
        } else {
            setting
        }

    /** The sentence the Advanced page and the diagnostics give for [decision]. */
    fun describe(decision: RenderDecision): String =
        when (decision.reason) {
            RenderReason.Off -> "Automatic: the graphics card draws the window."
            RenderReason.Flag -> "Compatibility mode, asked for by the $FLAG flag."
            RenderReason.Environment -> "Compatibility mode, asked for by $ENVIRONMENT."
            RenderReason.Setting -> "Compatibility mode, chosen in Advanced."
            RenderReason.AfterCrash -> "Compatibility mode, because Inkstone closed unexpectedly."
        }
}
