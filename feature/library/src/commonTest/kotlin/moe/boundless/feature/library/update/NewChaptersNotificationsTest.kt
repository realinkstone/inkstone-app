package moe.boundless.feature.library.update

import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryUpdateSettings
import moe.boundless.core.model.library.NewChapterArrival
import moe.boundless.core.model.library.NewChaptersNotification
import moe.boundless.core.model.library.TitleNotification
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The ports of `library_update_decision_test` (the plan), `grouped_notification_test` and `notification_content_test`. */
class NewChaptersNotificationsTest {
    private fun item(
        title: String,
        n: Int,
        blurred: Boolean = false,
    ) = NotifiedTitle(key = "ext:$title", title = title, newChapters = n, blurred = blurred)

    private fun items(count: Int) = List(count) { item("Title $it", it + 1) }

    private fun plan(
        titles: List<NotifiedTitle>,
        notify: Boolean = true,
        perTitle: Boolean = false,
    ) = NewChaptersNotifications.plan(titles, notify, perTitle)

    private fun grouped(
        titles: List<NotifiedTitle>,
        hide: Boolean = false,
    ) = NewChaptersNotifications.groupedContent(plan(titles), hide)

    // The plan

    @Test
    fun `nothing updated is never worth a notification`() {
        assertTrue(plan(emptyList(), perTitle = true).isEmpty)
    }

    @Test
    fun `notifications turned off give no plan even with real updates`() {
        assertTrue(plan(items(2), notify = false, perTitle = true).isEmpty)
    }

    @Test
    fun `one banner per title within the cap`() {
        val titles = items(3)

        val plan = plan(titles, perTitle = true)

        assertEquals(titles, plan.perTitle)
        assertEquals(0, plan.groupedTitleCount)
        assertTrue(plan.grouped.isEmpty())
    }

    @Test
    fun `exactly the cap still uses banners`() {
        val titles = items(NewChaptersNotifications.PER_TITLE_CAP)

        val plan = plan(titles, perTitle = true)

        assertEquals(titles, plan.perTitle)
        assertEquals(0, plan.groupedTitleCount)
    }

    @Test
    fun `over the cap falls back to one grouped summary`() {
        val titles = items(NewChaptersNotifications.PER_TITLE_CAP + 1)

        val plan = plan(titles, perTitle = true)

        assertTrue(plan.perTitle.isEmpty())
        assertEquals(titles.size, plan.groupedTitleCount)
        assertEquals(titles.sumOf { it.newChapters }, plan.groupedChapterCount)
    }

    @Test
    fun `with banners off it is always one grouped summary`() {
        val plan = plan(items(1), perTitle = false)

        assertTrue(plan.perTitle.isEmpty())
        assertEquals(1, plan.groupedTitleCount)
        assertEquals(1, plan.groupedChapterCount)
    }

    @Test
    fun `the grouped titles are the most new chapters first and then by name`() {
        val plan = plan(listOf(item("Beta", 1), item("Alpha", 1), item("Gamma", 4)))

        assertEquals(listOf("Gamma", "Alpha", "Beta"), plan.grouped.map { it.title })
        assertEquals(3, plan.groupedTitleCount)
        assertEquals(6, plan.groupedChapterCount)
    }

    // What the grouped summary says

    @Test
    fun `the summary names each title with how many chapters it gained`() {
        val content = grouped(listOf(item("Solo Leveling", 2), item("Ode to the Brave", 1), item("Elmut", 1)))

        assertEquals("4 new chapters across 3 titles.", content.summary)
        assertEquals(listOf("Solo Leveling +2", "Elmut +1", "Ode to the Brave +1"), content.lines)
        assertEquals("New Chapters", content.title)
        assertFalse(content.secret)
    }

    @Test
    fun `one chapter and one title are singular`() {
        val content = grouped(listOf(item("Only", 1)))

        assertEquals("1 new chapter across 1 title.", content.summary)
        assertEquals(listOf("Only +1"), content.lines)
    }

    @Test
    fun `eight titles are named and the rest are counted`() {
        val titles = List(12) { item("Title ${it.toString().padStart(2, '0')}", 1) }

        val content = grouped(titles)

        assertEquals(NewChaptersNotifications.GROUPED_LINES + 1, content.lines.size)
        assertEquals("and 4 more titles", content.lines.last())
        assertEquals("Title 00 +1", content.lines.first())
    }

    @Test
    fun `one more title is singular`() {
        val titles = List(9) { item("T$it", 1) }

        assertEquals("and 1 more title", grouped(titles).lines.last())
    }

    @Test
    fun `Hide Notification Content names nothing`() {
        val content = grouped(listOf(item("Secret Book", 3)), hide = true)

        assertEquals(emptyList(), content.lines)
        assertEquals("New chapters are ready in your library.", content.summary)
        assertFalse(content.summary.contains("Secret Book"))
        assertFalse(content.secret)
    }

    @Test
    fun `a blurred title is counted and never named and makes the summary secret`() {
        val content = grouped(listOf(item("Plain Book", 2), item("Blurred Book", 5, blurred = true)))

        assertEquals("7 new chapters across 2 titles.", content.summary)
        assertEquals(listOf("Plain Book +2", "and 1 more title"), content.lines)
        assertTrue(content.lines.none { it.contains("Blurred") })
        assertTrue(content.secret)
    }

    @Test
    fun `when every title is blurred only the counts show`() {
        val content = grouped(listOf(item("Blurred Book", 5, blurred = true)))

        assertEquals(emptyList(), content.lines)
        assertEquals("5 new chapters across 1 title.", content.summary)
        assertTrue(content.secret)
    }

    @Test
    fun `Hide Notification Content on a blurred title is generic and still secret`() {
        val content = grouped(listOf(item("Blurred Book", 5, blurred = true)), hide = true)

        assertEquals("New chapters are ready in your library.", content.summary)
        assertTrue(content.secret)
    }

    @Test
    fun `a title with line breaks stays on one line`() {
        val content = grouped(listOf(item("Two\nLines   Here", 1)))

        assertEquals(listOf("Two Lines Here +1"), content.lines)
    }

    @Test
    fun `tabs and no-break spaces collapse too and the ends are trimmed`() {
        val content = grouped(listOf(item("  A\tB\u00A0\u00A0C\r\n  ", 2)))

        assertEquals(listOf("A B C +2"), content.lines)
    }

    // What one banner says

    @Test
    fun `a visible title keeps its name`() {
        val content = NewChaptersNotifications.perTitleContent(item("Some Title", 3), hideContent = false)

        assertEquals(TitleNotification("ext:Some Title", "Some Title", "3 new chapters.", secret = false), content)
    }

    @Test
    fun `one chapter reads in the singular`() {
        assertEquals("1 new chapter.", NewChaptersNotifications.perTitleContent(item("T", 1), hideContent = false).body)
    }

    @Test
    fun `a blurred title is generic and secret even with Hide Notification Content off`() {
        val content = NewChaptersNotifications.perTitleContent(item("Some Title", 3, blurred = true), hideContent = false)

        assertEquals("New Chapters", content.title)
        assertEquals("A title in your library has new chapters.", content.body)
        assertTrue(content.secret)
    }

    @Test
    fun `Hide Notification Content alone is generic but not secret`() {
        val content = NewChaptersNotifications.perTitleContent(item("Some Title", 3), hideContent = true)

        assertEquals("New Chapters", content.title)
        assertFalse(content.secret)
    }

    @Test
    fun `Hide Notification Content on a blurred title is generic and secret`() {
        val content = NewChaptersNotifications.perTitleContent(item("Some Title", 3, blurred = true), hideContent = true)

        assertEquals("New Chapters", content.title)
        assertTrue(content.secret)
    }

    @Test
    fun `a banner title with line breaks is one line`() {
        assertEquals("Two Lines", NewChaptersNotifications.perTitleContent(item("Two\nLines", 2), hideContent = false).title)
    }

    // From arrivals

    private fun arrival(
        title: String,
        delta: Int,
        source: String = "ext",
    ) = NewChapterArrival(SeriesRef(source, title), title, delta, contentRating = null)

    private fun build(
        arrivals: List<NewChapterArrival>,
        settings: LibraryUpdateSettings = LibraryUpdateSettings(),
        action: (NewChapterArrival) -> ContentAction = { ContentAction.Show },
    ) = NewChaptersNotifications.build(arrivals, settings, action)

    @Test
    fun `nothing arrived or notifications off give no notification`() {
        assertNull(build(emptyList()))
        assertNull(build(listOf(arrival("A", 1)), LibraryUpdateSettings(notifyOnNewChapters = false)))
    }

    @Test
    fun `banners carry the library key of their title`() {
        val settings = LibraryUpdateSettings(perTitleNotifications = true)

        val notification =
            assertIs<NewChaptersNotification.PerTitle>(build(listOf(arrival("A", 1), arrival("B", 2, source = "other")), settings))

        assertEquals(listOf("ext:A", "other:B"), notification.items.map { it.key })
        assertEquals(listOf("1 new chapter.", "2 new chapters."), notification.items.map { it.body })
    }

    @Test
    fun `a title the Library hides is dropped before anything is counted`() {
        val settings = LibraryUpdateSettings(perTitleNotifications = true)

        val notification =
            build(listOf(arrival("Hidden", 9), arrival("Shown", 1)), settings) {
                when (it.title) {
                    "Hidden" -> ContentAction.Hide
                    else -> ContentAction.Show
                }
            }

        assertEquals(listOf("Shown"), assertIs<NewChaptersNotification.PerTitle>(notification).items.map { it.title })
    }

    @Test
    fun `when the Library hides every title there is no notification`() {
        assertNull(build(listOf(arrival("Hidden", 9))) { ContentAction.Hide })
    }

    @Test
    fun `the hidden ones do not push the banners over the cap`() {
        val settings = LibraryUpdateSettings(perTitleNotifications = true)
        val arrivals = List(7) { arrival("T$it", 1) }

        val notification = build(arrivals, settings) { if (it.title < "T2") ContentAction.Hide else ContentAction.Show }

        // Seven arrived, two are hidden: five are left, which is still within the banner cap.
        assertEquals(5, assertIs<NewChaptersNotification.PerTitle>(notification).items.size)
    }

    @Test
    fun `a blurred arrival is counted and the summary is secret`() {
        val notification =
            build(listOf(arrival("A", 2), arrival("B", 3))) {
                when (it.title) {
                    "B" -> ContentAction.Blur
                    else -> ContentAction.Show
                }
            }

        val grouped = assertIs<NewChaptersNotification.Grouped>(notification)
        assertEquals("5 new chapters across 2 titles.", grouped.summary)
        assertEquals(listOf("A +2", "and 1 more title"), grouped.lines)
        assertTrue(grouped.secret)
    }

    @Test
    fun `Hide Notification Content reaches the grouped summary`() {
        val notification = build(listOf(arrival("A", 2)), LibraryUpdateSettings(hideNotificationContent = true))

        val grouped = assertIs<NewChaptersNotification.Grouped>(notification)
        assertEquals(emptyList(), grouped.lines)
        assertEquals("New chapters are ready in your library.", grouped.summary)
    }
}
