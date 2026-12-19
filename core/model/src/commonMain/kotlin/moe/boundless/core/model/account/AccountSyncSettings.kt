package moe.boundless.core.model.account

/**
 * The choices of the account's automatic sync, kept on the device. [auto] sends every chapter the reader marks read or unread to the
 * account at once and brings the marks other devices made. [readCursorEpochMillis] is how far the marks of other devices have been
 * brought, or null before the first sync, which starts from the moment the first sync runs. [cursorOwner] is the reader the cursor
 * belongs to, so launching the app again as the same reader keeps it and only another reader starts their own.
 * [pendingMarks] is the read marks not yet sent to the account, as JSON, kept so closing the app before they go loses none.
 */
public data class AccountSyncSettings(
    val auto: Boolean = true,
    val readCursorEpochMillis: Long? = null,
    val cursorOwner: String? = null,
    val pendingMarks: String? = null,
)
