package com.bugsee.kmp.nsexception

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BugseeNSExceptionTest {

    @Test
    fun `the name carries the Kotlin class`() {
        val exception = BugseeNSException(IllegalStateException("boom"))

        assertEquals("KmpManagedException: kotlin.IllegalStateException", exception.name)
    }

    @Test
    fun `a throwable without a cause keeps its message as the reason`() {
        assertEquals("boom", BugseeNSException(RuntimeException("boom")).reason)
        assertNull(BugseeNSException(RuntimeException()).reason)
    }

    @Test
    fun `each cause follows the message on its own line`() {
        val throwable = RuntimeException(
            "Outer exception",
            IllegalStateException("Inner cause", IllegalArgumentException("Root")),
        )

        assertEquals(
            "Outer exception\n" +
                "Caused by: kotlin.IllegalStateException: Inner cause\n" +
                "Caused by: kotlin.IllegalArgumentException: Root",
            BugseeNSException(throwable).reason,
        )
    }

    @Test
    fun `a cause without a message is named by its class`() {
        val throwable = RuntimeException(null, IllegalStateException())

        assertEquals("Caused by: kotlin.IllegalStateException", BugseeNSException(throwable).reason)
    }

    @Test
    fun `a long cause chain is cut`() {
        var throwable: Throwable = RuntimeException("cause 0")
        for (i in 1..20) throwable = RuntimeException("cause $i", throwable)

        val lines = BugseeNSException(throwable).reason!!.lines()

        assertEquals("cause 20", lines.first())
        assertEquals(11, lines.size) // the message and 10 causes
        assertTrue(lines.drop(1).all { it.startsWith("Caused by: kotlin.RuntimeException: cause ") })
    }

    @Test
    fun `the frames stay those of the throwable`() {
        val throwable = RuntimeException("Outer", IllegalStateException("Inner"))
        val exception = BugseeNSException(throwable)

        // The throwable's frames without its constructors (#71), so they start in this test.
        val symbols = exception.callStackSymbols()
        val first = symbols.first() as String
        assertEquals(throwable.getStackTrace().toList().takeLast(symbols.size), symbols)
        assertTrue("BugseeNSExceptionTest#the frames stay those of the throwable" in first, first)
        assertEquals(symbols.size, exception.callStackReturnAddresses().size)
    }

    @Test
    fun `a cause cycle stops at the first repeat`() {
        val first = LinkedException("first")
        val second = LinkedException("second")
        first.next = second
        second.next = first

        assertEquals(
            "first\nCaused by: com.bugsee.kmp.nsexception.LinkedException: second",
            BugseeNSException(first).reason,
        )
    }

    @Test
    fun `a cause whose toString throws is named by its class`() {
        val throwable = RuntimeException("Outer", BrokenToStringException())

        assertEquals(
            "Outer\nCaused by: com.bugsee.kmp.nsexception.BrokenToStringException",
            BugseeNSException(throwable).reason,
        )
    }

    // The crash hook builds its report here: a getter that throws must not lose the report.
    @Test
    fun `a message getter that throws leaves the message out`() {
        val throwable = BrokenMessageException(cause = IllegalStateException("Inner"))

        assertEquals("Caused by: kotlin.IllegalStateException: Inner", BugseeNSException(throwable).reason)
    }

    @Test
    fun `a cause getter that throws ends the causes`() {
        assertEquals("Outer", BugseeNSException(BrokenCauseException("Outer")).reason)
    }
}

private class BrokenMessageException(cause: Throwable) : Exception(cause) {
    override val message: String get() = throw IllegalStateException("message failed")
}

private class BrokenCauseException(message: String) : Exception(message) {
    override val cause: Throwable get() = throw IllegalStateException("cause failed")
}

// Throwable.cause is open: a subclass can link two exceptions into a cycle.
private class LinkedException(message: String) : Exception(message) {
    var next: Throwable? = null
    override val cause: Throwable? get() = next
}

private class BrokenToStringException : Exception("unused") {
    override fun toString(): String = throw IllegalStateException("toString failed")
}
