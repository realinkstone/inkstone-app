package moe.boundless.data.sources.webview.scripts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import moe.boundless.core.common.Cancellable
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.common.ErrorLog
import moe.boundless.core.common.LogLevel
import moe.boundless.core.webview.WebViewHostRegistry
import moe.boundless.data.sources.SourceLimits
import moe.boundless.data.sources.webview.BrowserVerifier

/**
 * The one [BrowserVerifier]: port of the Flutter `BrowserVerificationCoordinator`, for a site's own check that the app
 * cannot solve by itself. A source asks to show a page, the reader looks at it and closes it, and the source tries its
 * request again. Whether the check cleared is only knowable by that retry, so closing is all this waits for.
 *
 * The reader has one page in front of them, so the host is asked for one thing at a time. A second request for the
 * address already shown, or already waiting, joins that sheet and returns when it closes. A request for another address
 * waits its turn behind it, where Dart replaced the open sheet and left the first caller waiting for ever.
 *
 * A sheet is closed after [SourceLimits.browserVerification], counted from when the reader is shown it, and the host is
 * cancelled so the page goes away. When the last caller waiting for a sheet is cancelled, the sheet is withdrawn the same
 * way, or dropped from the queue if it was not shown yet.
 *
 * Callers and host callbacks arrive on any thread, so everything goes through one inbox that a single coroutine drains.
 * The sheets are touched by that coroutine alone and need no lock.
 */
internal class BrowserVerificationCoordinator(
    private val webView: WebViewHostRegistry,
    dispatchers: DispatcherProvider,
    private val errorLog: ErrorLog,
) : BrowserVerifier {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
    private val inbox = Channel<Event>(Channel.UNLIMITED)
    private var current: Sheet? = null
    private val queued = mutableListOf<Sheet>()

    init {
        scope.launch {
            for (event in inbox) handleSafely(event)
        }
    }

    override suspend fun verify(url: String) {
        val waiter = Waiter(url)
        inbox.trySend(Event.Join(waiter))
        try {
            waiter.closed.await()
        } catch (cancelled: CancellationException) {
            inbox.trySend(Event.Leave(waiter))
            throw cancelled
        }
    }

    private class Waiter(
        val url: String,
    ) {
        val closed = CompletableDeferred<Unit>()
    }

    /** One page for the reader, with everyone waiting for it and the handle that closes it. */
    private class Sheet(
        val url: String,
    ) {
        val waiters = mutableListOf<Waiter>()
        var handle: Cancellable? = null
        var limit: Job? = null
    }

    private sealed interface Event {
        class Join(
            val waiter: Waiter,
        ) : Event

        class Leave(
            val waiter: Waiter,
        ) : Event

        class Closed(
            val sheet: Sheet,
        ) : Event

        class Expired(
            val sheet: Sheet,
        ) : Event
    }

    /** A thrown error must not end the loop, or no page could ever be shown again until the app restarts. */
    @Suppress("TooGenericExceptionCaught")
    private fun handleSafely(event: Event) {
        try {
            when (event) {
                is Event.Join -> join(event.waiter)
                is Event.Leave -> leave(event.waiter)
                is Event.Closed -> if (event.sheet === current) end(event.sheet, cancelHost = false)
                is Event.Expired -> if (event.sheet === current) end(event.sheet, cancelHost = true)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The page check queue hit an error: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
        }
    }

    private fun join(waiter: Waiter) {
        val sheet = (listOfNotNull(current) + queued).firstOrNull { it.url == waiter.url }
        if (sheet != null) {
            sheet.waiters += waiter
            return
        }
        queued += Sheet(waiter.url).also { it.waiters += waiter }
        showNext()
    }

    /** A caller that was cancelled wants no answer. The sheet goes with its last caller. */
    private fun leave(waiter: Waiter) {
        val sheet = (listOfNotNull(current) + queued).firstOrNull { waiter in it.waiters } ?: return
        sheet.waiters -= waiter
        if (sheet.waiters.isNotEmpty()) return
        if (sheet === current) end(sheet, cancelHost = true) else queued -= sheet
    }

    /** The reader closed the sheet, or its limit ran out, or nobody waits for it. Everyone still waiting is released. */
    private fun end(
        sheet: Sheet,
        cancelHost: Boolean,
    ) {
        current = null
        if (cancelHost) stop(sheet.handle)
        release(sheet)
        showNext()
    }

    private fun release(sheet: Sheet) {
        sheet.limit?.cancel()
        sheet.waiters.forEach { it.closed.complete(Unit) }
        sheet.waiters.clear()
    }

    /** Shows the sheet that has waited longest. A host that cannot show one releases its callers at once. */
    @Suppress("TooGenericExceptionCaught")
    private fun showNext() {
        while (current == null && queued.isNotEmpty()) {
            val sheet = queued.removeAt(0)
            current = sheet
            sheet.limit =
                scope.launch {
                    delay(SourceLimits.browserVerification)
                    inbox.trySend(Event.Expired(sheet))
                }
            try {
                sheet.handle = webView.host.showPage(sheet.url) { inbox.trySend(Event.Closed(sheet)) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                errorLog.record("The web view could not show a page: ${failure.message.orEmpty()}".trim(), LogLevel.Error)
                current = null
                release(sheet)
            }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun stop(handle: Cancellable?) {
        try {
            handle?.cancel()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            errorLog.record("The web view could not close a page: ${failure.message.orEmpty()}".trim(), LogLevel.Warning)
        }
    }
}
