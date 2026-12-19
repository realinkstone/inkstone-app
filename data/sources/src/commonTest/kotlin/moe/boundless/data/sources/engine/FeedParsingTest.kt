package moe.boundless.data.sources.engine

import moe.boundless.core.model.SourceFeed
import kotlin.test.Test
import kotlin.test.assertEquals

class FeedParsingTest {
    @Test
    fun `feeds keep their order`() {
        assertEquals(
            listOf(SourceFeed("latest", "Latest"), SourceFeed("hot", "Hot")),
            parseFeeds("""[{"id":"latest","name":"Latest"},{"id":"hot","name":"Hot"}]"""),
        )
    }

    @Test
    fun `an id that is not text is read as text and a missing name falls back to the id`() {
        assertEquals(
            listOf(SourceFeed("3", "3"), SourceFeed("true", "Yes")),
            parseFeeds("""[{"id":3},{"id":true,"name":"Yes"}]"""),
        )
    }

    @Test
    fun `an entry with no id or that is not an object is skipped and the rest are kept`() {
        assertEquals(
            listOf(SourceFeed("ok", "Ok")),
            parseFeeds("""[1,"x",null,{"name":"No id"},{"id":null},{"id":"ok","name":"Ok"},[1]]"""),
        )
    }

    @Test
    fun `a name that is not text falls back to the id`() {
        assertEquals(listOf(SourceFeed("a", "a")), parseFeeds("""[{"id":"a","name":5}]"""))
    }

    @Test
    fun `a result that is not an array or not JSON means no feeds`() {
        for (text in listOf("{}", "null", "\"x\"", "5", "not json", "[", "")) assertEquals(emptyList(), parseFeeds(text), text)
    }

    @Test
    fun `an empty array means no feeds`() {
        assertEquals(emptyList(), parseFeeds("[]"))
    }
}
