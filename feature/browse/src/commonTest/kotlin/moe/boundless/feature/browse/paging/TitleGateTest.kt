package moe.boundless.feature.browse.paging

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentRules
import moe.boundless.core.model.ContentSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TitleGateTest {
    private val signedIn = ContentRules(signedIn = true)

    @Test
    fun `a title with no rating is always shown`() {
        assertEquals(ContentAction.Show, TitleGate(ContentRules(), null).actionFor(null))
        assertEquals(ContentAction.Show, TitleGate(ContentRules(ContentSettings(unknownAction = ContentAction.Hide)), null).actionFor(null))
    }

    @Test
    fun `a title that lists a tag left out is hidden whatever its case`() {
        val gate = TitleGate(ContentRules(), null).leaving(setOf("horror"))

        assertEquals(ContentAction.Hide, gate.actionFor(null, listOf("Action", "HORROR")))
        assertEquals(ContentAction.Show, gate.actionFor(null, listOf("Action")))
        assertEquals(ContentAction.Show, gate.actionFor(null))
    }

    @Test
    fun `leaving a tag out changes what the gate says about the cards`() {
        val plain = TitleGate(ContentRules(), null)

        assertNotEquals(plain.keywords, plain.leaving(setOf("horror")).keywords)
    }

    @Test
    fun `the rules decide a title with a rating`() {
        val gate = TitleGate(signedIn, null)

        assertEquals(ContentAction.Show, gate.actionFor(ContentRating.Unknown))
        assertEquals(ContentAction.Blur, gate.actionFor(ContentRating.Mature))
        assertEquals(ContentAction.Hide, gate.actionFor(ContentRating.Restricted))
    }

    @Test
    fun `signed out a mature title follows the saved action`() {
        val gate = TitleGate(ContentRules(ContentSettings(matureAction = ContentAction.Show)), null)

        assertEquals(ContentAction.Show, gate.actionFor(ContentRating.Mature))
    }

    @Test
    fun `the floor of a source raises every title`() {
        val gate = TitleGate(signedIn, ContentRating.Mature)

        assertEquals(ContentAction.Blur, gate.actionFor(null))
        assertEquals(ContentAction.Blur, gate.actionFor(ContentRating.Unknown))
        assertEquals(ContentAction.Hide, gate.actionFor(ContentRating.Restricted))
    }

    @Test
    fun `the outcomes list what the gate does to each kind of title`() {
        assertEquals(
            listOf(ContentAction.Show, ContentAction.Show, ContentAction.Blur, ContentAction.Hide),
            TitleGate(signedIn, null).outcomes,
        )
    }

    @Test
    fun `gates with the same outcomes are equal in what they decide`() {
        val plain = TitleGate(signedIn, null)
        val withUnrelatedSetting = TitleGate(ContentRules(ContentSettings(showAdultSources = true), signedIn = true), null)

        assertEquals(plain.outcomes, withUnrelatedSetting.outcomes)
    }

    @Test
    fun `gates that decide differently have different outcomes`() {
        val hideMature = ContentRules(ContentSettings(matureAction = ContentAction.Hide))

        assertNotEquals(TitleGate(signedIn, null).outcomes, TitleGate(hideMature, null).outcomes)
        assertNotEquals(TitleGate(signedIn, null).outcomes, TitleGate(signedIn, ContentRating.Mature).outcomes)
    }
}
