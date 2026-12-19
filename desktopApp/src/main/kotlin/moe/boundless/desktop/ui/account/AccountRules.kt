package moe.boundless.desktop.ui.account

/** The rules of the Account pieces that need no window. */
internal object AccountRules {
    /** The one letter in the avatar disc of a person who has no picture. */
    fun initialOf(name: String): String =
        name
            .trim()
            .take(1)
            .uppercase()
            .ifEmpty { "?" }
}
