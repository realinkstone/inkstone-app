package moe.boundless.data.local.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TextFormatsTest {
    @Test
    fun `plain text is used as it is without a byte order mark`() {
        assertEquals("one\n\ntwo", PlainText.text("﻿one\n\ntwo".encodeToByteArray()))
    }

    @Test
    fun `markdown loses only the markers that start a line`() {
        val md = "# Title\n**bold** word\n_note_ here\n`code` tail\nmid * star\n"
        assertEquals("Title\nbold** word\nnote_ here\ncode` tail\nmid * star\n", PlainText.markdown(md.encodeToByteArray()))
    }

    @Test
    fun `comic info gives the title details and the cover page`() {
        val xml =
            """
            <ComicInfo>
              <Series>Dungeon Painter</Series><Title>The Start</Title><Number>12.5</Number>
              <Summary>A painter.</Summary><Writer>Kim</Writer>
              <Pages><Page Image="0"/><Page Image="1" Type="FrontCover"/></Pages>
            </ComicInfo>
            """.trimIndent()
        val info = ComicInfoReader.read(xml.encodeToByteArray())!!
        assertEquals("Dungeon Painter", info.series)
        assertEquals("The Start", info.title)
        assertEquals(12.5, info.number)
        assertEquals("A painter.", info.summary)
        assertEquals("Kim", info.author)
        assertEquals(1, info.frontCoverPageIndex)
    }

    @Test
    fun `comic info with nothing in it has nothing`() {
        val info = ComicInfoReader.read("<ComicInfo><Series> </Series></ComicInfo>".encodeToByteArray())!!
        assertNull(info.series)
        assertNull(info.number)
        assertNull(info.frontCoverPageIndex)
    }
}
