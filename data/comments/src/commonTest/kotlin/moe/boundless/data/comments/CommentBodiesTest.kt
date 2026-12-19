package moe.boundless.data.comments

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentBodiesTest {
    @Test
    fun `one to three emoji are jumbo with or without spaces`() {
        for (body in listOf("🔥", " 🔥 ", "🔥🔥", "💀 🤣 😭", "❤️", "✨")) {
            assertTrue(CommentBodies.isJumboEmoji(body), body)
        }
    }

    @Test
    fun `a sequence of joined emoji a skin tone or a flag counts as one`() {
        assertTrue(CommentBodies.isJumboEmoji("👨‍👩‍👧"), "a family")
        assertTrue(CommentBodies.isJumboEmoji("👍🏽"), "a thumb with a skin tone")
        assertTrue(CommentBodies.isJumboEmoji("🇯🇵"), "a flag")
    }

    @Test
    fun `words digits no text and too many emoji are not jumbo`() {
        for (body in listOf("", "   ", "lol 🔥", "🔥 lol", "12", "a", "🔥🔥🔥🔥", "️")) {
            assertFalse(CommentBodies.isJumboEmoji(body), body)
        }
    }

    @Test
    fun `a lone link to an image is shown as the image`() {
        assertEquals("https://media.tenor.com/abc/cat.gif", CommentBodies.standaloneImageUrl(" https://media.tenor.com/abc/cat.gif "))
        assertEquals("https://i.imgur.com/Xy12.png?x=1", CommentBodies.standaloneImageUrl("https://i.imgur.com/Xy12.png?x=1"))
        assertEquals("https://example.com/a/b.GIF", CommentBodies.standaloneImageUrl("https://example.com/a/b.GIF"))
        assertEquals(
            "https://media.giphy.com/media/giphy123/giphy.gif",
            CommentBodies.standaloneImageUrl("https://media.giphy.com/media/giphy123/giphy.gif"),
        )
    }

    @Test
    fun `a giphy page names its image and keeps the id's case`() {
        assertEquals(
            "https://media.giphy.com/media/AbC123xyz/giphy.gif",
            CommentBodies.standaloneImageUrl("https://giphy.com/gifs/cat-dance-AbC123xyz"),
        )
    }

    @Test
    fun `text around a link other pages and other schemes stay text`() {
        assertNull(CommentBodies.standaloneImageUrl("look https://media.tenor.com/abc/cat.gif"))
        assertNull(CommentBodies.standaloneImageUrl("https://tenor.com/view/cat-dance-gif-12345"))
        assertNull(CommentBodies.standaloneImageUrl("https://example.com/page"))
        assertNull(CommentBodies.standaloneImageUrl("ftp://example.com/a.gif"))
        assertNull(CommentBodies.standaloneImageUrl(""))
    }
}
