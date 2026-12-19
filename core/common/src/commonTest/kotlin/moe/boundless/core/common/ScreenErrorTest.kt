package moe.boundless.core.common

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ScreenErrorTest {
    @Test
    fun `every app error keeps its message`() {
        val errors =
            listOf(
                AppError.InvalidInput("a"),
                AppError.Network("b"),
                AppError.Http(500, "c"),
                AppError.Parse("d"),
                AppError.Source("e"),
                AppError.Blocked("f"),
                AppError.Challenge("https://x.example", "g"),
                AppError.NotFound("h"),
                AppError.Storage("i"),
            )

        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g", "h", "i"), errors.map { it.toScreenError().message })
    }

    @Test
    fun `each app error maps to its own kind`() {
        assertEquals(ErrorKind.Input, AppError.InvalidInput("x").toScreenError().kind)
        assertEquals(ErrorKind.Network, AppError.Network("x").toScreenError().kind)
        assertEquals(ErrorKind.Http, AppError.Http(404, "x").toScreenError().kind)
        assertEquals(ErrorKind.Parse, AppError.Parse("x").toScreenError().kind)
        assertEquals(ErrorKind.Source, AppError.Source("x").toScreenError().kind)
        assertEquals(ErrorKind.Blocked, AppError.Blocked("x").toScreenError().kind)
        assertEquals(ErrorKind.Challenge, AppError.Challenge("https://x.example", "x").toScreenError().kind)
        assertEquals(ErrorKind.NotFound, AppError.NotFound("x").toScreenError().kind)
        assertEquals(ErrorKind.Storage, AppError.Storage("x").toScreenError().kind)
    }

    @Test
    fun `a security check keeps the origin the engine verified`() {
        val error = AppError.Challenge("https://site.example", "Could not get past site.example's Cloudflare check.").toScreenError()

        assertEquals("https://site.example", error.challengeOrigin)
    }

    @Test
    fun `other errors carry no origin`() {
        assertNull(AppError.Network("x").toScreenError().challengeOrigin)
    }
}
