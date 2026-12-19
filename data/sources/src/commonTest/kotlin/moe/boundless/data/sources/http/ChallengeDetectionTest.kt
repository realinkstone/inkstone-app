package moe.boundless.data.sources.http

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChallengeDetectionTest {
    private fun reply(
        status: Int,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
    ) = SourceResponse(status, headers, body)

    @Test
    fun `a 403 with the mitigation header is a check`() {
        assertTrue(looksLikeChallenge(reply(403, headers = mapOf("cf-mitigated" to "challenge"))))
    }

    @Test
    fun `the mitigation header is read in any case`() {
        assertTrue(looksLikeChallenge(reply(503, headers = mapOf("cf-mitigated" to "Challenge"))))
    }

    @Test
    fun `a 403 or 503 with the interstitial text is a check`() {
        assertTrue(looksLikeChallenge(reply(403, "<title>Just a moment...</title>")))
        assertTrue(looksLikeChallenge(reply(503, "<div class=\"cf-turnstile\"></div>")))
        assertTrue(looksLikeChallenge(reply(403, "<script src=\"https://challenges.cloudflare.com/x.js\"></script>")))
    }

    @Test
    fun `the markers are matched in any case`() {
        assertTrue(looksLikeChallenge(reply(403, "JUST A MOMENT")))
    }

    @Test
    fun `a plain 403 or 503 from the site is left alone`() {
        assertFalse(looksLikeChallenge(reply(403, "Forbidden")))
        assertFalse(looksLikeChallenge(reply(503, "Service unavailable")))
    }

    @Test
    fun `other statuses are never a check even with the markers`() {
        assertFalse(looksLikeChallenge(reply(200, "Just a moment", mapOf("cf-mitigated" to "challenge"))))
        assertFalse(looksLikeChallenge(reply(404, "cf-turnstile")))
        assertFalse(looksLikeChallenge(reply(429, "challenges.cloudflare.com")))
    }

    @Test
    fun `a marker after the first 4096 characters is not seen`() {
        val late = "a".repeat(4096) + "Just a moment"
        assertFalse(looksLikeChallenge(reply(403, late)))
        assertFalse(looksLikeChallengeBody(late))
    }

    @Test
    fun `a marker ending exactly at 4096 characters is seen`() {
        val body = "a".repeat(4096 - "just a moment".length) + "just a moment"
        assertTrue(looksLikeChallengeBody(body))
    }

    private val proofOfWorkPage =
        """<!doctype html><html lang="en"><head><meta charset="utf-8"><link rel="stylesheet" href="challenge-assets/challenge.css">
        <script src="challenge-assets/challenge.js" defer></script><title>MangaDex - Browser verification...</title></head>
        <body><h1>Browser verification</h1><p>Checking that you're not a bot...</p></body></html>"""

    @Test
    fun `a 200 that is a proof of work page is a check`() {
        assertTrue(looksLikeProofOfWorkPage(proofOfWorkPage))
        assertTrue(looksLikeChallenge(reply(200, proofOfWorkPage)))
    }

    @Test
    fun `the proof of work page needs both markers`() {
        assertFalse(looksLikeChallenge(reply(200, "<title>Browser verification settings</title>")))
        assertFalse(looksLikeChallenge(reply(200, "<script src=\"challenge-assets/challenge.js\"></script>")))
        assertFalse(looksLikeChallenge(reply(200, "<html><body>An ordinary page</body></html>")))
    }

    @Test
    fun `a proof of work page is not taken for a check on other statuses`() {
        assertFalse(looksLikeChallenge(reply(404, proofOfWorkPage)))
        assertFalse(looksLikeChallenge(reply(429, proofOfWorkPage)))
    }

    @Test
    fun `a 403 with the bot check text is a check`() {
        assertTrue(looksLikeChallenge(reply(403, "Bot challenge not passed, refresh this page.")))
    }

    @Test
    fun `the bot check text on a 200 is not a check`() {
        assertFalse(looksLikeChallenge(reply(200, "Bot challenge not passed, refresh this page.")))
    }

    // The head of a live Anubis challenge (lore.kernel.org, v1.26.2, read 2026-11-02), apostrophe escaped as the site sends it.
    private val anubisPage =
        """<!doctype html><html lang="en"><head><title>Making sure you&#39;re not a bot!</title><link rel="stylesheet" href="/.within.website/x/xess/xess.min.css?cachebuster=v1.26.2"><meta name="viewport" content="width=device-width, initial-scale=1.0"><meta name="robots" content="noindex,nofollow"></head><body><h1>Making sure you&#39;re not a bot!</h1></body></html>"""

    // Anubis's own refusal: it carries the same asset prefix but is a block, not a check a browser can clear.
    private val anubisRefusal =
        """<!doctype html><html><head><title>Access Denied</title></head><body><h1>Oh noes!</h1><p>Access Denied: error code 9e4edb5b6b850c41.</p><img src="/.within.website/x/cmd/anubis/static/img/reject.webp"></body></html>"""

    @Test
    fun `a 200 that is an Anubis page is a check`() {
        assertTrue(looksLikeAnubisPage(anubisPage))
        assertTrue(looksLikeChallenge(reply(200, anubisPage)))
    }

    @Test
    fun `the Anubis page needs all three markers and a 200`() {
        assertFalse(looksLikeChallenge(reply(200, "<title>Making sure you&#39;re not a bot!</title>")))
        assertFalse(looksLikeChallenge(reply(200, "<link href=\"/.within.website/x/xess/xess.min.css\">")))
        assertFalse(looksLikeChallenge(reply(200, "<html><body>An ordinary page</body></html>")))
        assertFalse(looksLikeChallenge(reply(404, anubisPage)))
        assertFalse(looksLikeChallenge(reply(429, anubisPage)))
    }

    @Test
    fun `Anubis's own refusal is not a check`() {
        assertFalse(looksLikeChallenge(reply(200, anubisRefusal)))
        assertFalse(looksLikeChallenge(reply(403, anubisRefusal)))
    }

    @Test
    fun `a Vercel challenge is a check on a 403 or a 429`() {
        assertTrue(looksLikeChallenge(reply(403, headers = mapOf("x-vercel-mitigated" to "challenge"))))
        assertTrue(looksLikeChallenge(reply(429, headers = mapOf("x-vercel-mitigated" to "Challenge"))))
        assertTrue(looksLikeChallenge(reply(403, "<html><head><title>Vercel Security Checkpoint</title></head></html>")))
        assertTrue(looksLikeChallenge(reply(429, "<title>VERCEL SECURITY CHECKPOINT</title>")))
    }

    @Test
    fun `a Vercel refusal or another status is not a check`() {
        assertFalse(looksLikeChallenge(reply(403, headers = mapOf("x-vercel-mitigated" to "deny"))))
        assertFalse(looksLikeChallenge(reply(200, headers = mapOf("x-vercel-mitigated" to "challenge"))))
        assertFalse(looksLikeChallenge(reply(404, "<title>Vercel Security Checkpoint</title>")))
        assertFalse(looksLikeChallenge(reply(403, "Forbidden")))
    }

    @Test
    fun `a header with another value is not a check`() {
        assertFalse(looksLikeChallenge(reply(403, "Forbidden", mapOf("cf-mitigated" to "other"))))
    }
}
