package moe.boundless.feature.sources.home

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SavedRepo
import moe.boundless.core.model.SourceContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.testing.testInstalled
import moe.boundless.feature.sources.MediumFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourcesHomeListTest {
    @Test
    fun `the screen is not loaded until both lists were read`() =
        runHomeTest(installed = layoutSources(), settle = false) {
            assertFalse(state.isLoaded)

            settle()

            assertTrue(state.isLoaded)
        }

    @Test
    fun `the list is the default layout with installed sources pinned first and a move up action`() =
        runHomeTest(
            installed = layoutSources(),
            saved = listOf(SavedRepo("https://example.com/repo", "Example")),
        ) {
            assertEquals(listOf("inst-two", "inst-one", "inst-three"), listedIds)
            assertEquals(listOf("Installed Two", "Installed One", "Installed Three"), state.installed.map { it.name })
            assertEquals(MediumFilter.All, state.mediumFilter)
            assertEquals(listOf(RepoItem("https://example.com/repo", "Example")), state.repos)
            assertTrue(state.installed.any { it.canMoveUp })
        }

    @Test
    fun `an installed source carries its details`() =
        runHomeTest(
            installed =
                listOf(
                    testInstalled(id = "ext", name = "Ext", version = "2.1.0", medium = SourceMedium.Novel, enabled = false, pinned = true)
                        .copy(language = "ja", iconUrl = "https://cdn.example.com/ext.png"),
                ),
        ) {
            val item = state.installed.single()

            assertEquals("Ext", item.name)
            assertEquals("2.1.0", item.version)
            assertEquals("ja", item.language)
            assertEquals(SourceMedium.Novel, item.medium)
            assertEquals(ImageRef(url = "https://cdn.example.com/ext.png", sourceId = "ext"), item.icon)
            assertTrue(item.pinned)
            assertFalse(item.enabled)
            assertFalse(item.checkingUpdate)
        }

    @Test
    fun `a source without an icon address has no icon`() =
        runHomeTest(installed = listOf(testInstalled(id = "ext"))) {
            assertNull(state.installed.single().icon)
        }

    @Test
    fun `a source shows its own declared rating when no override is set`() =
        runHomeTest(installed = listOf(testInstalled(id = "ext", rating = SourceContentRating.Safe))) {
            assertEquals(SourceContentRating.Safe, state.installed.single().rating)
        }

    @Test
    fun `a source shows the override once one is set while the declared rating stays`() =
        runHomeTest(
            installed = listOf(testInstalled(id = "ext", rating = SourceContentRating.Safe, ratingOverride = SourceContentRating.Mature)),
        ) {
            assertEquals(SourceContentRating.Mature, state.installed.single().rating)
            assertEquals(SourceContentRating.Safe, installedStore.get("ext")?.rating)
        }

    @Test
    fun `an override below the declared rating is still what the badge shows`() =
        runHomeTest(
            installed = listOf(testInstalled(id = "ext", rating = SourceContentRating.Mature, ratingOverride = SourceContentRating.Safe)),
        ) {
            assertEquals(SourceContentRating.Safe, state.installed.single().rating)
        }

    @Test
    fun `a rating override set later changes the badge live`() =
        runHomeTest(installed = listOf(testInstalled(id = "ext", rating = SourceContentRating.Safe))) {
            installedStore.setRatingOverride("ext", SourceContentRating.Restricted)
            settle()

            assertEquals(SourceContentRating.Restricted, state.installed.single().rating)

            installedStore.setRatingOverride("ext", null)
            settle()

            assertEquals(SourceContentRating.Safe, state.installed.single().rating)
        }

    @Test
    fun `the installed count is taken before the medium filter`() =
        runHomeTest(installed = mixedMediums()) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Novels))

            assertEquals(3, state.installedCount)
            assertEquals(2, state.installed.size)
        }

    @Test
    fun `the all filter lists every medium`() =
        runHomeTest(installed = mixedMediums()) {
            assertEquals(listOf("comic", "novel", "both"), listedIds)
        }

    @Test
    fun `the comics filter lists comics and sources that have both`() =
        runHomeTest(installed = mixedMediums()) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Comics))

            assertEquals(MediumFilter.Comics, state.mediumFilter)
            assertEquals(listOf("comic", "both"), listedIds)
        }

    @Test
    fun `the novels filter lists novels and sources that have both`() =
        runHomeTest(installed = mixedMediums()) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Novels))

            assertEquals(listOf("novel", "both"), listedIds)
        }

    @Test
    fun `no source under a filter is told apart from nothing installed`() =
        runHomeTest(installed = listOf(testInstalled(id = "comic", medium = SourceMedium.Comics))) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Novels))

            assertTrue(state.installed.isEmpty())
            assertEquals(1, state.installedCount)
        }

    @Test
    fun `a source repeated by the store is listed once and counted once`() =
        runHomeTest(
            installed =
                listOf(
                    testInstalled(id = "ext", name = "First"),
                    testInstalled(id = "other"),
                    testInstalled(id = "ext", name = "Second"),
                ),
        ) {
            assertEquals(listOf("ext", "other"), listedIds)
            assertEquals("First", state.installed.first().name)
            assertEquals(2, state.installedCount)
        }

    @Test
    fun `a repository repeated by the store is listed once`() =
        runHomeTest(
            saved =
                listOf(
                    SavedRepo("https://a.example/repo", "First"),
                    SavedRepo("https://b.example/repo", "B"),
                    SavedRepo("https://a.example/repo", "Second"),
                ),
        ) {
            assertEquals(listOf("https://a.example/repo", "https://b.example/repo"), state.repos.map { it.url })
            assertEquals("First", state.repos.first().name)
        }

    @Test
    fun `an install elsewhere shows in the list live`() =
        runHomeTest(installed = listOf(testInstalled(id = "one"))) {
            installedStore.inner.add(testInstalled(id = "two"))
            settle()

            assertEquals(listOf("one", "two"), listedIds)
        }

    @Test
    fun `the first load is traced from the start to the first state`() =
        runHomeTest(installed = layoutSources(), settle = false) {
            assertEquals(listOf("begin screen.sources.load"), tracer.events)

            settle()

            assertEquals(listOf("begin screen.sources.load", "end screen.sources.load"), tracer.events)
        }

    @Test
    fun `later changes do not trace again`() =
        runHomeTest(installed = layoutSources()) {
            send(SourcesHomeEvent.MediumFilterChanged(MediumFilter.Comics))
            installedStore.inner.add(testInstalled(id = "extra"))
            settle()

            assertEquals(listOf("begin screen.sources.load", "end screen.sources.load"), tracer.events)
        }

    @Test
    fun `leaving before the first load ends the span`() =
        runHomeTest(installed = layoutSources(), settle = false) {
            leave()

            assertEquals(listOf("begin screen.sources.load", "end screen.sources.load"), tracer.events)
        }

    @Test
    fun `the state is built on the default dispatcher`() =
        runHomeTest(installed = layoutSources(), settle = false) {
            assertEquals(0, defaultLane.dispatched)

            settle()

            assertTrue(defaultLane.dispatched > 0)
            assertEquals(3, state.installed.size)
        }

    private fun mixedMediums() =
        listOf(
            testInstalled(id = "comic", medium = SourceMedium.Comics),
            testInstalled(id = "novel", medium = SourceMedium.Novel),
            testInstalled(id = "both", medium = SourceMedium.Both),
        )
}
