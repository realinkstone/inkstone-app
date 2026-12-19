package moe.boundless.data.testing

import kotlin.time.Duration

/**
 * How much slower than the JVM a timing budget may run in this test binary. Kotlin/Native test binaries are
 * unoptimized debug builds, so their budgets are scaled; the real budgets of ADR 0008 are verified on release builds by
 * the benchmark module.
 */
public expect val perfBudgetScale: Int

/** The environment variable that loosens every timing budget by a whole number, for a machine busy with other builds. */
internal const val PERF_SLACK_VARIABLE: String = "BOUNDLESS_PERF_SLACK"

/** [base] stretched for the platform the tests run on. */
public fun scaledBudget(base: Duration): Duration = base * perfBudgetScale
