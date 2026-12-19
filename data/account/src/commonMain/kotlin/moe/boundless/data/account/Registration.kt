package moe.boundless.data.account

/** What a person types to make an account, and the check they passed. */
public data class RegisterInput(
    val email: String,
    val username: String,
    val password: String,
    val passwordConfirm: String,
    val captchaToken: String,
    val notifyReleases: Boolean = false,
    val notifyMarketing: Boolean = false,
)

/** The site's messages for a form that did not pass, each for its own field. [form] is about no one field, such as a refused check. */
public data class RegisterFieldErrors(
    val email: String? = null,
    val username: String? = null,
    val password: String? = null,
    val passwordConfirm: String? = null,
    val form: String? = null,
) {
    /** Whether the site had nothing to say about any field. */
    public val isEmpty: Boolean get() = email == null && username == null && password == null && passwordConfirm == null && form == null
}

/** How making an account ended, when the call itself worked. */
public sealed interface RegisterResult {
    /** The account exists and this device is signed in to it. */
    public data object SignedIn : RegisterResult

    /** The account exists but its address has to be confirmed from the email first, so nothing is signed in yet. */
    public data class PendingEmail(
        val email: String,
    ) : RegisterResult

    /** The form did not pass. Nothing was made. */
    public data class Invalid(
        val errors: RegisterFieldErrors,
    ) : RegisterResult
}

/** Which of the two pictures on a profile. */
public enum class ProfileImageKind(
    internal val route: String,
) {
    Avatar("avatar"),
    Banner("banner"),
}

/** The changes to a profile. A null field is left as it is on the server. */
public data class ProfileChanges(
    val displayName: String? = null,
    val bio: String? = null,
    val accent: String? = null,
)
