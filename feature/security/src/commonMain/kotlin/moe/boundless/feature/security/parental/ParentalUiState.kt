package moe.boundless.feature.security.parental

/** What the Parental Controls page is showing. */
public enum class ParentalStage {
    /** Nothing is set up: the page offers to set Parental Controls up. */
    Setup,

    /** A PIN guards the settings and has not been entered in this run. */
    Locked,

    /** Choosing the first PIN. */
    CreatingPin,

    /** Choosing a new PIN for settings already in force. */
    ChangingPin,

    /** The settings. */
    Unlocked,
}

/** A choice that waits for the reader's confirmation. */
public enum class ParentalPending {
    /** Turns off the reading hours and the blocklist, and forgets the PIN. */
    Disable,

    /** The same from the locked page, for a PIN that is forgotten: it asks the device first. */
    Reset,
}

/** Which change the current PIN is being asked for, inside an unlocked page. */
public enum class ParentalVerify {
    /** Before choosing a new PIN. */
    ChangePin,

    /** Before the confirmation of turning Parental Controls off. */
    Disable,
}

/** Everything the Parental Controls page shows. */
public data class ParentalUiState(
    val isLoaded: Boolean = false,
    val stage: ParentalStage = ParentalStage.Setup,
    /** Digits typed, 0 to 4, for the dots. */
    val dots: Int = 0,
    /** True while the second entry of a new PIN is being typed. */
    val confirming: Boolean = false,
    /** The wrong PIN, mismatch or lockout notice under the dots. */
    val error: String? = null,
    /** True while a lockout runs: the pad does not answer. */
    val keypadLocked: Boolean = false,
    val readingHoursEnabled: Boolean = false,
    val startMinute: Int = 480,
    val endMinute: Int = 1320,
    val keywords: List<String> = emptyList(),
    val pending: ParentalPending? = null,
    /** Set while the locked stage asks for the current PIN before Change PIN or Disable; null for the plain locked page. */
    val verifying: ParentalVerify? = null,
)

/** What the Parental Controls page tells its state holder. */
public sealed interface ParentalEvent {
    public data object StartSetup : ParentalEvent

    public data class Digit(
        val value: Int,
    ) : ParentalEvent

    public data object Backspace : ParentalEvent

    /** Cancels choosing a PIN: back to the setup page, or to the settings when changing one or when asked for the PIN to change it. */
    public data object CancelPin : ParentalEvent

    public data object StartChangePin : ParentalEvent

    public data class SetReadingHours(
        val enabled: Boolean,
    ) : ParentalEvent

    public data class SetStart(
        val minute: Int,
    ) : ParentalEvent

    public data class SetEnd(
        val minute: Int,
    ) : ParentalEvent

    public data class AddKeyword(
        val text: String,
    ) : ParentalEvent

    public data class RemoveKeyword(
        val keyword: String,
    ) : ParentalEvent

    public data object AskDisable : ParentalEvent

    /** Reset Parental Controls on the locked page, for a forgotten PIN. */
    public data object AskReset : ParentalEvent

    public data object ConfirmPending : ParentalEvent

    public data object DismissPending : ParentalEvent
}
