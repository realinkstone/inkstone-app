package moe.boundless.kmp.benchmark

import androidx.test.platform.app.InstrumentationRegistry

/** Which source a journey installs and opens. */
internal sealed interface SourceChoice {
    /** Whatever source comes first, which is the only one on a fresh install. */
    data object First : SourceChoice

    /** The source whose name contains [name]. The match is case sensitive. */
    data class Named(
        val name: String,
    ) : SourceChoice
}

/**
 * What a run is told through instrumentation arguments (`-e repoUrl ...` with `am instrument`,
 * `-Pandroid.testInstrumentationRunnerArguments.repoUrl=...` with Gradle). A blank value counts as not given, so an
 * unset Gradle property cannot turn into an empty address.
 */
internal data class JourneyArguments(
    val repoUrl: String,
    val source: SourceChoice,
) {
    companion object {
        const val REPO_URL_KEY = "repoUrl"
        const val SOURCE_NAME_KEY = "sourceName"
        const val DEFAULT_REPO_URL = "https://boundless.moe/repo"

        /** Reads the arguments the running instrumentation was started with. */
        fun read(): JourneyArguments {
            val bundle = InstrumentationRegistry.getArguments()
            return from { key -> bundle.getString(key) }
        }

        /** Builds the arguments from any lookup, so the defaults do not depend on the framework. */
        fun from(lookup: (String) -> String?): JourneyArguments {
            val repoUrl = lookup(REPO_URL_KEY)?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_REPO_URL
            val sourceName = lookup(SOURCE_NAME_KEY)?.trim()?.takeIf { it.isNotEmpty() }
            return JourneyArguments(repoUrl, sourceName?.let { SourceChoice.Named(it) } ?: SourceChoice.First)
        }
    }
}
