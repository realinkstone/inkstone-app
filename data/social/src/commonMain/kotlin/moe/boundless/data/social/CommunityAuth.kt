package moe.boundless.data.social

/**
 * The signed in reader's token. The feature layer binds it to the account, because this module may not use `data/account`.
 * Null means signed out: a call that needs the account then fails as unauthorized without touching the network.
 */
public fun interface CommunityAuth {
    public suspend fun accessToken(): String?
}
