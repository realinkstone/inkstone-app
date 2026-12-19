package moe.boundless.kmp.updates

import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.TitleNotification
import moe.boundless.core.model.navigation.AppLink
import moe.boundless.core.model.navigation.AppLinkParser
import moe.boundless.core.model.navigation.AppTab
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationSpecsTest {
    private fun perTitle(vararg keys: String): List<AndroidNotificationSpec> =
        NotificationSpecs.of(NewChaptersNotification.PerTitle(keys.map { banner(it) }))

    @Test
    fun `the content intent carries the library link`() {
        val specs = perTitle("a:1", "b:2") + NotificationSpecs.of(groupedSummary())

        assertEquals(3, specs.size)
        assertTrue(specs.all { it.contentLink == "boundless://library" })
    }

    @Test
    fun `the library link lands on the Library tab through the shared parser`() {
        assertEquals(AppLink.OpenTab(AppTab.Library), AppLinkParser.parse(NotificationSpecs.LIBRARY_LINK))
    }

    @Test
    fun `the channel is library_updates`() {
        assertEquals("library_updates", UpdatesChannel.ID)
    }

    @Test
    fun `every notification shares one group`() {
        val specs = perTitle("a:1", "b:2") + NotificationSpecs.of(groupedSummary())

        assertTrue(specs.all { it.groupKey == "moe.boundless.kmp.LIBRARY_UPDATES" })
    }

    @Test
    fun `the grouped summary has the Flutter id`() {
        assertEquals(9101, NotificationSpecs.GROUPED_ID)
        assertEquals(9101, NotificationSpecs.of(groupedSummary()).single().id)
    }

    @Test
    fun `a banner id is the base plus the masked hash of the key`() {
        val key = "mangadex:abc"

        assertEquals(9110, NotificationSpecs.TITLE_BASE_ID)
        assertEquals(9110 + (key.hashCode() and 0x3fffffff), perTitle(key).single().id)
    }

    @Test
    fun `a title id is stable across checks`() {
        val first = perTitle("mangadex:abc").single().id
        val later = perTitle("other:1", "mangadex:abc").last().id

        assertEquals(first, later)
        assertEquals(first, NotificationSpecs.titleId("mangadex:abc"))
    }

    @Test
    fun `two titles get different ids`() {
        val ids = perTitle("mangadex:1", "mangadex:2", "asura:1").map { it.id }

        assertEquals(3, ids.toSet().size)
    }

    @Test
    fun `a banner id stays in its band and never meets the summary id`() {
        val ids = (0 until 5_000).map { NotificationSpecs.titleId("source:title-$it") }

        assertTrue(ids.all { it in 9110..(9110 + 0x3fffffff) })
        assertTrue(ids.none { it == NotificationSpecs.GROUPED_ID })
    }

    @Test
    fun `a banner without a key takes its place in the batch`() {
        val specs = NotificationSpecs.of(NewChaptersNotification.PerTitle(listOf(banner(""), banner(""))))

        assertEquals(listOf(9110, 9111), specs.map { it.id })
    }

    @Test
    fun `a banner maps its title and body and has no inbox`() {
        val spec = perTitle("a:1").single()

        assertEquals("Title a:1", spec.title)
        assertEquals("2 new chapters.", spec.text)
        assertNull(spec.inbox)
    }

    @Test
    fun `five banners are five notifications`() {
        val specs = perTitle("a:1", "a:2", "a:3", "a:4", "a:5")

        assertEquals(5, specs.size)
        assertEquals(5, specs.map { it.id }.toSet().size)
    }

    @Test
    fun `no titles is no notifications`() {
        assertEquals(emptyList(), perTitle())
    }

    @Test
    fun `a grouped summary maps its lines and summary to the inbox style`() {
        val spec = NotificationSpecs.of(groupedSummary()).single()

        assertEquals("New Chapters", spec.title)
        assertEquals(
            InboxStyleSpec(
                lines = listOf("Alpha +2", "Beta +1"),
                contentTitle = "New Chapters",
                summaryText = "3 new chapters across 2 titles.",
            ),
            spec.inbox,
        )
    }

    @Test
    fun `the grouped text is the lines on separate rows`() {
        assertEquals("Alpha +2\nBeta +1", NotificationSpecs.of(groupedSummary()).single().text)
    }

    @Test
    fun `hide content maps a generic text with no inbox`() {
        val generic =
            NewChaptersNotification.Grouped(
                title = "New Chapters",
                summary = "New chapters are ready in your library.",
                lines = emptyList(),
                secret = false,
            )

        val spec = NotificationSpecs.of(generic).single()

        assertEquals("New Chapters", spec.title)
        assertEquals("New chapters are ready in your library.", spec.text)
        assertNull(spec.inbox)
    }

    @Test
    fun `a generic banner passes its generic text through`() {
        val generic =
            TitleNotification(
                key = "a:1",
                title = "New Chapters",
                body = "A title in your library has new chapters.",
                secret = false,
            )

        val spec = NotificationSpecs.of(NewChaptersNotification.PerTitle(listOf(generic))).single()

        assertEquals("New Chapters", spec.title)
        assertEquals("A title in your library has new chapters.", spec.text)
    }

    @Test
    fun `secret maps to secret visibility and the rest to private`() {
        assertEquals(LockScreenVisibility.Secret, NotificationSpecs.of(groupedSummary(secret = true)).single().visibility)
        assertEquals(LockScreenVisibility.Private, NotificationSpecs.of(groupedSummary(secret = false)).single().visibility)

        val banners = NotificationSpecs.of(NewChaptersNotification.PerTitle(listOf(banner("a:1", secret = true), banner("b:2"))))
        assertEquals(listOf(LockScreenVisibility.Secret, LockScreenVisibility.Private), banners.map { it.visibility })
    }
}
