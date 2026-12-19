package moe.boundless.data.sources.embed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The P.A.C.K.E.R reader: string work only, on scripts packed in both forms of the decoder. */
class PackerTest {
    @Test
    fun `tokens count like the packer does`() {
        assertEquals("0", Packer.token(0, 36))
        assertEquals("a", Packer.token(10, 36))
        assertEquals("z", Packer.token(35, 62))
        assertEquals("A", Packer.token(36, 62))
        assertEquals("Z", Packer.token(61, 62))
        assertEquals("10", Packer.token(62, 62))
        assertEquals("11", Packer.token(37, 36))
        assertEquals("1a", Packer.token(46, 36))
    }

    @Test
    fun `the short decoder form unpacks to the source`() {
        assertEquals(listOf(VIDHIDE_SOURCE), Packer.unpackAll(vidHidePage(VIDHIDE_PACKED_SHORT)))
    }

    @Test
    fun `the standard base 62 decoder form unpacks to the source`() {
        assertEquals(listOf(VIDHIDE_SOURCE), Packer.unpackAll(vidHidePage(VIDHIDE_PACKED_LONG)))
    }

    @Test
    fun `every packed script of a page is unpacked in order`() {
        val page = vidHidePage(VIDHIDE_PACKED_LONG) + vidHidePage(VIDHIDE_PACKED_SHORT)

        assertEquals(2, Packer.unpackAll(page).size)
    }

    @Test
    fun `a page with no packed script has nothing to unpack`() {
        assertEquals(emptyList(), Packer.unpackAll("<script>var a = function(p,a,c,k,e,d){ return p }('x', 1, 1, 'y'.split('|'))</script>"))
    }

    @Test
    fun `escaped quotes in the payload and words are read`() {
        // Token 0 is it's, token 1 stays itself because its word is empty.
        assertEquals("it's 1", Packer.unpack("0 1", 10, 2, listOf("it's", "")))
        val page =
            """eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}""" +
                """('0 \'1\'',10,2,'say|it\'s'.split('|'),0,{}))"""
        assertEquals(listOf("say 'it's'"), Packer.unpackAll(page))
    }

    @Test
    fun `a long payload does not overflow the stack`() {
        val body = "0 1 ".repeat(40_000)
        val page =
            """eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}""" +
                """('$body',36,2,'foo|bar'.split('|'),0,{}))"""

        val text = Packer.unpackAll(page).single()

        assertTrue(text.startsWith("foo bar foo bar"))
        assertEquals(40_000 * 8, text.length)
    }

    @Test
    fun `a payload full of escapes does not overflow the stack`() {
        val body = "0 \\'1\\' ".repeat(30_000)
        val page =
            """eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\b'+c.toString(a)+'\\b','g'),k[c]);return p}""" +
                """('$body',36,2,'foo|bar'.split('|'),0,{}))"""

        val text = Packer.unpackAll(page).single()

        assertTrue(text.startsWith("foo 'bar' foo 'bar'"))
        assertEquals(30_000 * 10, text.length)
    }

    @Test
    fun `an earlier closing brace and bracket in the decoder is skipped`() {
        val page =
            """eval(function(p,a,c,k,e,d){if(c){x()}(p)}while(c--){p=p.replace(c,k[c])}return p}('0 1',10,2,'say|it'.split('|'),0,{}))"""

        assertEquals(listOf("say it"), Packer.unpackAll(page))
    }

    @Test
    fun `a call cut off before its words is left out`() {
        assertEquals(emptyList(), Packer.unpackAll("""eval(function(p,a,c,k,e,d){return p}('0 1',10,2,'say|it"""))
    }

    @Test
    fun `numbers out of range are refused`() {
        assertNull(Packer.unpack("a", 1, 1, listOf("x")))
        assertNull(Packer.unpack("a", 63, 1, listOf("x")))
        assertNull(Packer.unpack("a", 36, 200_000, emptyList()))
        assertNull(Packer.unpack("a", 36, -1, emptyList()))
    }

    @Test
    fun `an output that grows past the cap is refused`() {
        val big = "x".repeat(300_000)
        val payload = List(20) { "0" }.joinToString(" ")

        assertNull(Packer.unpack(payload, 36, 1, listOf(big)))
    }

    @Test
    fun `a token with no word stays as written`() {
        assertEquals("a b c", Packer.unpack("0 1 c", 36, 2, listOf("a", "b")))
        assertTrue(Packer.unpack("zz", 36, 1, listOf("a")) == "zz")
    }
}
