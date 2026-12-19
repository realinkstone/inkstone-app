package moe.boundless.core.model.reader

/**
 * Whether a hardware key means forward (next page or chapter). [logicalForward] is the key's own meaning: Right, Down,
 * Space, Page Down and volume down are forward. [horizontal] marks the left and right arrows, the only keys that can follow a
 * right to left reading direction. [invert] flips every key, volume keys included.
 */
public fun resolveKeyForward(
    logicalForward: Boolean,
    horizontal: Boolean = false,
    rtl: Boolean = false,
    followReadingDirection: Boolean = false,
    invert: Boolean = false,
): Boolean {
    var forward = logicalForward
    if (horizontal && followReadingDirection && rtl) forward = !forward
    if (invert) forward = !forward
    return forward
}
