package app.inkstone.ui.app.pages

import moe.boundless.core.model.SourceMedium
import kotlin.test.Test
import kotlin.test.assertEquals

/** The kind chips on Browse show only when they would narrow the sources. */
class DiscoverKindsTest {
    private fun shown(vararg media: SourceMedium) = Kind.shownFor(media.toList()).map { it.label }

    @Test
    fun `one kind of source gets no chips`() {
        assertEquals(listOf("All"), shown())
        assertEquals(listOf("All"), shown(SourceMedium.Video, SourceMedium.Video))
        assertEquals(listOf("All"), shown(SourceMedium.Comics))
        assertEquals(listOf("All"), shown(SourceMedium.Novel, SourceMedium.Novel))
        // A source of comics and novels at once leaves nothing to narrow.
        assertEquals(listOf("All"), shown(SourceMedium.Both, SourceMedium.Both))
    }

    @Test
    fun `mixed sources get the kinds they hold`() {
        assertEquals(listOf("All", "Comics", "Video"), shown(SourceMedium.Comics, SourceMedium.Video))
        assertEquals(listOf("All", "Comics", "Novels"), shown(SourceMedium.Comics, SourceMedium.Novel))
        assertEquals(listOf("All", "Comics", "Novels", "Video"), shown(SourceMedium.Both, SourceMedium.Video))
        assertEquals(listOf("All", "Comics", "Novels"), shown(SourceMedium.Both, SourceMedium.Comics))
    }
}
