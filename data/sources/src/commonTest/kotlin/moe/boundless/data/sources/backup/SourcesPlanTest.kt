package moe.boundless.data.sources.backup

import moe.boundless.core.model.SavedRepo
import kotlin.test.Test
import kotlin.test.assertEquals

class SourcesPlanTest {
    private fun repo(
        url: String,
        name: String = "",
    ) = SavedRepo(url, name)

    @Test
    fun `every repo record is counted once`() {
        val saved = listOf(repo("https://a.example.org", "A"))
        val file = listOf(repo("https://a.example.org/"), repo("https://b.example.org", "B"), repo("https://b.example.org"), repo("oops"))

        val plan = SourcesPlan.repos(file, saved)

        assertEquals(listOf(repo("https://b.example.org", "B")), plan.toAdd)
        assertEquals(2, plan.present)
        assertEquals(1, plan.unreadable)
        assertEquals(file.size, plan.toAdd.size + plan.present + plan.unreadable)
    }

    @Test
    fun `every id record is counted once`() {
        val file = listOf("a", "have", "a", " ", "b")

        val plan = SourcesPlan.ids(file, setOf("have"))

        assertEquals(listOf("a", "b"), plan.toInstall)
        assertEquals(2, plan.present)
        assertEquals(1, plan.unreadable)
        assertEquals(file.size, plan.toInstall.size + plan.present + plan.unreadable)
    }

    @Test
    fun `an id is kept as the file wrote it`() {
        assertEquals(listOf(" a "), SourcesPlan.ids(listOf(" a "), emptySet()).toInstall)
    }

    @Test
    fun `the search order puts the saved repos of the file first`() {
        val saved = listOf(repo("https://a.example.org"), repo("https://b.example.org"), repo("https://c.example.org"))
        val file = listOf(repo("https://c.example.org/"), repo("https://z.example.org"), repo("https://b.example.org"))

        assertEquals(
            listOf("https://c.example.org", "https://b.example.org", "https://a.example.org"),
            SourcesPlan.searchOrder(file, saved),
        )
    }

    @Test
    fun `the search order without a file is the saved order`() {
        val saved = listOf(repo("https://a.example.org"), repo("https://b.example.org"))

        assertEquals(listOf("https://a.example.org", "https://b.example.org"), SourcesPlan.searchOrder(emptyList(), saved))
    }
}
