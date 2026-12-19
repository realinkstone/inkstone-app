package moe.boundless.core.common

/**
 * A short notice for the reader that is not the screen's content: "Updated Foo", "Could not install Bar". The view shows
 * it once (a snackbar, an alert) and sends the screen's `MessageShown(id)` event, which clears it. [text] is safe to show
 * as written. A state holder authors it in English and shared code does not localize it (design section 4): a stated
 * exception, because a message names data from several results at once.
 */
public data class UserMessage(
    val id: Long,
    val text: String,
    val isError: Boolean = false,
)
