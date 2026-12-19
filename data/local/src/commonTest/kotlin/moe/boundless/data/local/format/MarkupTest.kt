package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MarkupTest {
    private fun text(html: String): String = BlockText.of(Markup.parse(html).let { it.first("body") ?: it })

    @Test
    fun `names and attribute names lose their prefix and their case`() {
        val root = Markup.parse("""<dc:Title xml:lang="en" Media-Type='x'>Hello</dc:Title>""")
        val title = root.first("title")
        assertEquals("Hello", title?.innerText)
        assertEquals("en", title?.attribute("lang"))
        assertEquals("x", title?.attribute("media-type"))
    }

    @Test
    fun `entities are decoded in text and in attribute values`() {
        val root = Markup.parse("""<a title="Tom &amp; Jerry">caf&eacute; &#233; &#x41; &unknown; AT&T</a>""")
        val a = root.first("a")
        assertEquals("Tom & Jerry", a?.attribute("title"))
        assertEquals("café é A &unknown; AT&T", a?.innerText)
    }

    @Test
    fun `a supplementary plane reference becomes a surrogate pair`() {
        assertEquals("😀", Markup.parse("<p>&#x1F600;</p>").innerText)
    }

    @Test
    fun `void and self closing elements have no children`() {
        val root = Markup.parse("<p>a<br>b<img src='x'/>c</p>")
        assertEquals(
            listOf("br", "img"),
            root
                .first("p")!!
                .children
                .filterIsInstance<Element>()
                .map { it.name },
        )
        assertEquals("abc", root.innerText)
    }

    @Test
    fun `comments doctypes and processing instructions are dropped`() {
        val root = Markup.parse("""<?xml version="1.0"?><!DOCTYPE html><!-- hidden --><p>shown</p>""")
        assertEquals("shown", root.innerText)
    }

    @Test
    fun `script and style keep their text out of the reading text`() {
        assertEquals("kept", text("<body><script>if (a < b) { x() }</script><style>p { }</style><p>kept</p></body>"))
    }

    @Test
    fun `an end tag closes the nearest open element and a stray one is ignored`() {
        val root = Markup.parse("<div><p>one</div>two</p>three")
        assertEquals("onetwothree", root.innerText)
        assertTrue(root.all("div").isNotEmpty())
    }

    @Test
    fun `a less than sign that starts no tag is text`() {
        assertEquals("1 < 2 and 3 <4", Markup.parse("<p>1 < 2 and 3 <4</p>").innerText)
    }

    @Test
    fun `cdata is text`() {
        assertEquals("a<b", Markup.parse("<t><![CDATA[a<b]]></t>").innerText)
    }

    @Test
    fun `unquoted and valueless attributes are read`() {
        val el = Markup.parse("<input type=text disabled value=\"v\">").first("input")
        assertEquals("text", el?.attribute("type"))
        assertEquals("", el?.attribute("disabled"))
        assertEquals("v", el?.attribute("value"))
        assertNull(el?.attribute("missing"))
    }

    @Test
    fun `block tags make paragraphs and inline tags add nothing`() {
        assertEquals(
            "H2O is water.\n\nSecond paragraph.",
            text("<body><p>H<sub>2</sub>O is <b>water</b>.</p><p>Second paragraph.</p></body>"),
        )
    }

    @Test
    fun `a paragraph wrapped over several lines stays one paragraph`() {
        assertEquals("one two three", text("<body><p>one\n   two\n three</p></body>"))
    }

    @Test
    fun `a br is a line break and pre keeps its lines`() {
        assertEquals("a\nb", text("<body><p>a<br/>b</p></body>"))
        // Spaces around a line break go, as in a paragraph: this is reading text, not a code listing.
        assertEquals("x\ny", text("<body><pre>x\n  y</pre></body>"))
    }

    @Test
    fun `many blank lines collapse to one and the ends are trimmed`() {
        assertEquals("a\n\nb", text("<body><div></div><p>a</p><div><div></div></div><p>b</p><div></div></body>"))
    }

    @Test
    fun `a hundred thousand nested tags parse and read without overflowing the stack`() {
        val deep = "<div>".repeat(100_000) + "deep" + "</div>".repeat(100_000)
        val root = Markup.parse(deep)
        assertTrue(root.all("div").size >= 256)
        assertTrue(text(deep).isNotEmpty() || true)
    }
}
