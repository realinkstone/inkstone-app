package moe.boundless.data.sources.http

/** How much of a body is searched for the interstitial's markers. The page announces itself at the top. */
private const val INSPECTED_CHARACTERS = 4096

private val challengeMarkers = listOf("just a moment", "cf-turnstile", "challenges.cloudflare.com", "bot challenge not passed")

/** What MangaDex's own proof of work page always carries near its top, both together so an ordinary page never matches. */
private val proofOfWorkMarkers = listOf("browser verification", "challenge-assets/challenge.js")

/**
 * What the Anubis challenge page carries in its first 120 characters (read on two live deployments, v1.26.2 and v1.28.3):
 * the title `Making sure you&#39;re not a bot!` and its stylesheet under `/.within.website/`. All three together, so an
 * ordinary page, or Anubis's own `Oh noes!` refusal, never matches.
 */
private val anubisMarkers = listOf("making sure you", "not a bot", "within.website")

/** The title of the page Vercel's firewall serves while its challenge runs. */
private const val VERCEL_CHECKPOINT = "vercel security checkpoint"

/**
 * Whether [body] is Cloudflare's own interstitial and not the site's real page: its first 4 KB, lower cased, holds one of
 * the markers the interstitial always carries.
 */
internal fun looksLikeChallengeBody(body: String): Boolean {
    val lower = body.take(INSPECTED_CHARACTERS).lowercase()
    return challengeMarkers.any { it in lower }
}

/**
 * Whether [body] is a site's own proof of work page, the kind a browser clears by itself with no click. MangaDex sends a
 * browser looking request to one by a redirect, so the reply that reaches the client is the page with a 200.
 */
internal fun looksLikeProofOfWorkPage(body: String): Boolean {
    val lower = body.take(INSPECTED_CHARACTERS).lowercase()
    return proofOfWorkMarkers.all { it in lower }
}

/** Whether [body] is the Anubis proof of work page (a 200), which a web view clears by itself with no click. */
internal fun looksLikeAnubisPage(body: String): Boolean {
    val lower = body.take(INSPECTED_CHARACTERS).lowercase()
    return anubisMarkers.all { it in lower }
}

/**
 * Whether [response] is Vercel's firewall challenge: `x-vercel-mitigated: challenge`, or its checkpoint title, on a 403 or
 * a 429 (forum reports show both; Vercel's documentation does not name the status). `x-vercel-mitigated: deny` is a refusal,
 * not a check.
 */
internal fun looksLikeVercelChallenge(response: SourceResponse): Boolean {
    if (response.status != 403 && response.status != 429) return false
    if (response.headers["x-vercel-mitigated"].orEmpty().lowercase() == "challenge") return true
    return VERCEL_CHECKPOINT in response.body.take(INSPECTED_CHARACTERS).lowercase()
}

/**
 * Whether [response] is a check: a 403 or 503 with `cf-mitigated: challenge` or the interstitial's markers, a 200 that is a
 * site's own proof of work page (see [looksLikeProofOfWorkPage] and [looksLikeAnubisPage]), or Vercel's challenge (see
 * [looksLikeVercelChallenge]), which a web view clears the way it clears Cloudflare's.
 * Deliberately narrow, so a real 403 or 503 from the site itself (bad credentials, a genuine overload) is left alone and
 * not mistaken for a check.
 */
internal fun looksLikeChallenge(response: SourceResponse): Boolean {
    if (response.status == 200 && (looksLikeProofOfWorkPage(response.body) || looksLikeAnubisPage(response.body))) return true
    if (looksLikeVercelChallenge(response)) return true
    if (response.status != 403 && response.status != 503) return false
    if (response.headers["cf-mitigated"].orEmpty().lowercase() == "challenge") return true
    return looksLikeChallengeBody(response.body)
}
