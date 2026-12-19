package moe.boundless.kmp.reader.comic

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals

class PageErrorsTest {
    @Test
    fun `an unreachable host is no connection`() {
        assertEquals(PageErrorKind.NoConnection, PageErrors.kindOf(UnknownHostException("host")))
        assertEquals(PageErrorKind.NoConnection, PageErrors.kindOf(ConnectException("refused")))
    }

    @Test
    fun `a slow host is a timeout`() {
        assertEquals(PageErrorKind.TimedOut, PageErrors.kindOf(SocketTimeoutException("slow")))
        assertEquals(PageErrorKind.TimedOut, PageErrors.kindOf(InterruptedIOException("timeout")))
    }

    @Test
    fun `the reason is found down the causes`() {
        val wrapped = IllegalStateException("outer", UnknownHostException("host"))
        assertEquals(PageErrorKind.NoConnection, PageErrors.kindOf(wrapped))
    }

    @Test
    fun `anything else is the generic line`() {
        assertEquals(PageErrorKind.Unknown, PageErrors.kindOf(IOException("bad bytes")))
        assertEquals(PageErrorKind.Unknown, PageErrors.kindOf(null))
    }

    @Test
    fun `a cause loop does not hang`() {
        val loop = IllegalStateException("a")
        loop.initCause(IllegalStateException("b", loop))
        assertEquals(PageErrorKind.Unknown, PageErrors.kindOf(loop))
    }
}
