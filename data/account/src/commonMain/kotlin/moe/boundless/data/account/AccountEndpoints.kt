package moe.boundless.data.account

// Inkstone keeps everything on the device and has no account server. These addresses use the
// reserved .invalid name, which never resolves, so the old account code cannot reach anything.
internal const val SUPABASE_URL = "https://account.invalid"

internal const val SUPABASE_PUBLISHABLE_KEY = ""

internal const val ACCOUNT_API = "https://account.invalid/api/app"

/** The key the session is kept under in the secret store. */
internal const val SESSION_KEY = "account.session"

/** An access token this close to its end is refreshed before it is used. */
internal const val REFRESH_MARGIN_SECONDS = 60L

/** Lifetime assumed when the server names none. GoTrue's own default is an hour. */
internal const val DEFAULT_LIFETIME_SECONDS = 3_600L
