package moe.boundless.data.testing

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import platform.posix.getenv

/** Ten on Kotlin/Native, whose test binaries are unoptimized, times BOUNDLESS_PERF_SLACK when set. */
@OptIn(ExperimentalForeignApi::class)
public actual val perfBudgetScale: Int =
    NATIVE_DEBUG_FACTOR * (getenv(PERF_SLACK_VARIABLE)?.toKString()?.toIntOrNull()?.coerceAtLeast(1) ?: 1)

private const val NATIVE_DEBUG_FACTOR = 10
