package moe.boundless.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** The dispatchers the app runs work on, so tests can replace them with a single test dispatcher. */
public interface DispatcherProvider {
    public val io: CoroutineDispatcher
    public val default: CoroutineDispatcher
    public val main: CoroutineDispatcher
}

public object DefaultDispatcherProvider : DispatcherProvider {
    override val io: CoroutineDispatcher = ioDispatcher
    override val default: CoroutineDispatcher = Dispatchers.Default
    override val main: CoroutineDispatcher = Dispatchers.Main
}

/** `Dispatchers.IO` is not visible from common code on every target, so each platform hands it over. */
internal expect val ioDispatcher: CoroutineDispatcher
