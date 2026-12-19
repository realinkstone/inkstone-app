package moe.boundless.core.model.reader

/** The most floating buttons a reader can pin. */
public const val MAX_FLOATING_BUTTONS: Int = 4

/** What the reader can do right now, which decides the floating buttons that make sense. */
public data class ReaderFloatingContext(
    val longStrip: Boolean,
    val rotationLockIgnored: Boolean,
    val autoPageTurnOn: Boolean,
    val canDownload: Boolean,
)

/** Whether [button] makes sense in [context]. A button that does not is left out of the reader, never shown dead. */
public fun ReaderFloatingButton.isAvailableIn(context: ReaderFloatingContext): Boolean =
    when (this) {
        ReaderFloatingButton.RotateScreen -> !context.rotationLockIgnored
        ReaderFloatingButton.AutoScroll -> context.longStrip || context.autoPageTurnOn
        ReaderFloatingButton.SharePage -> true
        ReaderFloatingButton.DownloadChapter -> context.canDownload
        ReaderFloatingButton.JumpToPage -> !context.longStrip
        ReaderFloatingButton.ReaderSettings -> true
    }

/** The picks that can be shown right now, in pick order. */
public fun visibleFloatingButtons(
    picks: List<ReaderFloatingButton>,
    context: ReaderFloatingContext,
): List<ReaderFloatingButton> = picks.filter { it.isAvailableIn(context) }

/** [picks] with [button] removed if present, else appended unless the cap is reached. */
public fun toggledFloatingButtons(
    picks: List<ReaderFloatingButton>,
    button: ReaderFloatingButton,
): List<ReaderFloatingButton> =
    when {
        button in picks -> picks.filter { it != button }
        picks.size >= MAX_FLOATING_BUTTONS -> picks
        else -> picks + button
    }

/** The stored pick list: unknown names dropped, repeats dropped, capped at [MAX_FLOATING_BUTTONS]. */
public fun floatingButtonsOfNames(names: List<String>): List<ReaderFloatingButton> {
    val out = ArrayList<ReaderFloatingButton>(MAX_FLOATING_BUTTONS)
    for (name in names) {
        val match = ReaderFloatingButton.entries.firstOrNull { it.storedName == name }
        if (match != null && match !in out) out.add(match)
        if (out.size == MAX_FLOATING_BUTTONS) break
    }
    return out
}

/** Rotate Screen's next lock: from unlocked it holds the orientation the screen is in now, from any lock it frees the screen. */
public fun nextSessionRotation(
    effective: RotationLock,
    portrait: Boolean,
): RotationLock =
    if (effective == RotationLock.Automatic) {
        if (portrait) RotationLock.Portrait else RotationLock.Landscape
    } else {
        RotationLock.Automatic
    }
