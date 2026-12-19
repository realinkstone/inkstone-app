package moe.boundless.kmp.benchmark

import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Collects the baseline profile by running the journeys the benchmarks measure: start up, a scrolled feed and an opened
 * series. Each journey writes its own file, and scripts/update-baseline-profile.sh merges them into the profile the app
 * ships. Run it on the app's `nonMinifiedRelease` build, never on `benchmark`, because the rules must name the classes
 * as they were before R8 renamed them.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {
    @get:Rule
    val rule = BaselineProfileRule()

    private val arguments = JourneyArguments.read()

    /** Also written as a startup profile, which R8 uses to place the start up code together in the dex. */
    @Test
    fun startup() =
        rule.collect(
            packageName = APP_PACKAGE,
            outputFilePrefix = "startup",
            includeInStartupProfile = true,
        ) {
            startupJourney()
        }

    @Test
    fun browseScroll() =
        rule.collect(packageName = APP_PACKAGE, outputFilePrefix = "browse-scroll") {
            launchApp()
            openSourceFeed(arguments)
            flingGrid()
        }

    @Test
    fun seriesOpen() =
        rule.collect(packageName = APP_PACKAGE, outputFilePrefix = "series-open") {
            launchApp()
            openSourceFeed(arguments)
            openFirstTitle()
        }
}
