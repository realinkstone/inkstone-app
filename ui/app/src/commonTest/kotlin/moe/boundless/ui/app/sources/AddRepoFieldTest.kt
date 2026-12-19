package moe.boundless.ui.app.sources

import moe.boundless.feature.sources.home.SourcesHomeEvent
import kotlin.test.Test
import kotlin.test.assertEquals

class AddRepoFieldTest {
    @Test
    fun `an accepted address empties the box once the holder has cleared its copy`() {
        val shown = addFieldAfterEcho(typed = "https://r.example", submitted = "https://r.example", echoed = "")

        assertEquals("", shown)
    }

    @Test
    fun `an echo of what was typed leaves the box alone`() {
        assertEquals("https://r.example", addFieldAfterEcho(typed = "https://r.example", submitted = null, echoed = "https://r.example"))
        assertEquals(
            "https://r.example",
            addFieldAfterEcho(typed = "https://r.example", submitted = "https://r.example", echoed = "https://r.example"),
        )
    }

    @Test
    fun `a reader who kept typing after the submit keeps the new text`() {
        val shown = addFieldAfterEcho(typed = "https://r.example/more", submitted = "https://r.example", echoed = "")

        assertEquals("https://r.example/more", shown)
    }

    @Test
    fun `an empty echo with nothing submitted leaves the box alone`() {
        assertEquals("abc", addFieldAfterEcho(typed = "abc", submitted = null, echoed = ""))
    }

    @Test
    fun `an empty box stays empty`() {
        assertEquals("", addFieldAfterEcho(typed = "", submitted = null, echoed = ""))
        assertEquals("", addFieldAfterEcho(typed = "", submitted = "", echoed = ""))
    }

    @Test
    fun `an edit tells the holder the text`() {
        assertEquals(listOf(SourcesHomeEvent.AddRepoUrlChanged("https://r")), addFieldEvents("https://r", submit = false))
    }

    @Test
    fun `a submit tells the holder the text first and then adds`() {
        assertEquals(
            listOf(SourcesHomeEvent.AddRepoUrlChanged("https://r.example"), SourcesHomeEvent.AddRepo),
            addFieldEvents("https://r.example", submit = true),
        )
    }

    @Test
    fun `submitting an empty box still reaches the holder so it can say what is missing`() {
        assertEquals(listOf(SourcesHomeEvent.AddRepoUrlChanged(""), SourcesHomeEvent.AddRepo), addFieldEvents("", submit = true))
    }
}
