package moe.boundless.data.sources.webview

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome

/**
 * The saved sessions of the sites sources talk to, as a screen sees them: a login the reader made in a web view, or a
 * Cloudflare check that was solved. Both are one record per site, as in the Flutter app, so [hasSession] is true after
 * either. Source settings shows "Logged in" and "Clear Saved Login" from it; a network screen offers [forgetAll].
 *
 * [siteUrl] is any address on the site, usually the source's website. Only the origin matters.
 */
public interface SourceSessions {
    /** Whether a live saved session exists for the site, now and after every change. */
    public fun hasSession(siteUrl: String): Flow<Boolean>

    /**
     * Shows the site's page in the web view host so the reader can log in, then saves the cookies it holds for the site
     * with the agent the browser used and an expiry of the longest cookie, else 30 days. Succeeds with true when a
     * session was saved and with false when the reader backed out. Fails with `InvalidInput` for an address that is not
     * http or https, and with `Storage` when the cookies cannot be kept for next time. On that failure the login still
     * works until the app closes ([hasSession] is true), so the screen should say it will not survive a relaunch.
     */
    public suspend fun logIn(siteUrl: String): Outcome<Boolean>

    /**
     * Forgets the session of one site, its cookies in the secure store first. Succeeds when there is none, and for an
     * address that is not http or https, which can have none. Fails with `Storage` when the secure store refuses: the
     * session is then still saved, so "Clear Saved Login" never reports success while the cookies are still there, and
     * trying again finishes the job. Only the app's record goes: the web view keeps its own cookies for the site, as the
     * Flutter app did (use [forgetAll] to clear those too).
     */
    public suspend fun forget(siteUrl: String): Outcome<Unit>

    /**
     * Forgets every session, for "clear saved logins and browser data". After the sessions it asks the web view host to
     * delete the cookies, web storage and saved HTTP credentials the web view kept (a later Cloudflare solve or login
     * capture reads that shared cookie store, so a login forgotten only here would come back), waiting at most 15
     * seconds, and it always empties the response cache. Fails with `Storage` like [forget], in which case the sessions
     * are still saved, and also with `Storage` when the host reports that it could not clear or never answers. The web
     * view step runs even when the sessions step failed. When both fail, the failure of the sessions is returned.
     */
    public suspend fun forgetAll(): Outcome<Unit>
}
