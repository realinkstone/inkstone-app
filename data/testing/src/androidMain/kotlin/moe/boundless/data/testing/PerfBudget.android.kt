package moe.boundless.data.testing

/** One on the Android host tests. Set BOUNDLESS_PERF_SLACK to loosen the budgets on a busy machine. */
public actual val perfBudgetScale: Int = System.getenv(PERF_SLACK_VARIABLE)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
