package moe.boundless.data.testing

/** One on the JVM. Set BOUNDLESS_PERF_SLACK to loosen the budgets on a machine that is busy with other builds. */
public actual val perfBudgetScale: Int = System.getenv(PERF_SLACK_VARIABLE)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
