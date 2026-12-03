package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import platform.Foundation.NSSelectorFromString
import swiftPMImport.com.bugsee.library.BugseeLogEventFilterBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import swiftPMImport.com.bugsee.library.BugseeLogEvent as NativeLogEvent

/**
 * The iOS log filter is a block given to the SDK's `+setLogEventFilter:` while a filter is set
 * (#68). These tests run the installed block as the SDK does for each console line:
 *   - the event the filter returns, changed or not, is kept, and `null` drops the line;
 *   - a throwing filter drops the line without crashing, and reports its first failure once.
 */
class LogFilterIosTest {

    private val internal = BugseeInternal()
    private var installed: BugseeLogEventFilterBlock = null
    private var installs = 0

    init {
        internal.installLogFilter = { installed = it; installs++ }
    }

    private fun makeNativeLog(text: String = "hello"): NativeLogEvent = NativeLogEvent().apply { this.text = text }

    /** Runs a line through the installed block; returns whether it answered, and its decision. */
    private fun filterLine(native: NativeLogEvent): Pair<Boolean, NativeLogEvent?> {
        var answered = false
        var decision: NativeLogEvent? = null
        assertNotNull(installed, "no log filter block is installed").invoke(native) { answered = true; decision = it }
        return answered to decision
    }

    // The SDK takes a delegate that implements bugseeFilterLog: as a log filter that is always set,
    // and sends every console line through it.
    @Test
    fun `the delegate does not implement the log filter`() {
        assertFalse(internal.bugseeDelegate.respondsToSelector(NSSelectorFromString("bugseeFilterLog:completionHandler:")))
    }

    @Test
    fun `a filter installs a block and null removes it`() {
        internal.setLogFilter { it }
        assertNotNull(installed)

        internal.setLogFilter(null)
        assertNull(installed)
        assertEquals(2, installs)
    }

    @Test
    fun `no event is not passed to the filter and is dropped`() {
        var calls = 0
        internal.setLogFilter { calls++; it }
        var answered = false
        var decision: NativeLogEvent? = makeNativeLog("sentinel")

        assertNotNull(installed).invoke(null) { answered = true; decision = it }

        assertEquals(0, calls)
        assertTrue(answered)
        assertNull(decision)
    }

    @Test
    fun `filter mutates message - the decision is the log with the new text`() {
        internal.setLogFilter { event -> event?.apply { message = "mutated" } }
        val native = makeNativeLog("original")

        val (answered, decision) = filterLine(native)

        assertTrue(answered)
        assertSame(native, decision)
        assertEquals("mutated", decision?.text, "In-place mutation should propagate")
    }

    @Test
    fun `filter returns null - the decision is null to drop the log`() {
        internal.setLogFilter { null }

        val (answered, decision) = filterLine(makeNativeLog("drop me"))

        assertTrue(answered, "The decision block must still be called when dropping")
        assertNull(decision)
    }

    @Test
    fun `filter returns another event - the decision is its native event`() {
        val replacementNative = makeNativeLog("replacement")
        val replacement = BugseeLogEvent(replacementNative)
        internal.setLogFilter { replacement }

        val (_, decision) = filterLine(makeNativeLog("original"))

        assertSame(replacementNative, decision)
        assertEquals("replacement", decision?.text)
    }

    // The SDK drops a line whose filter fails, and so does the wrapper (#56).
    @Test
    fun `filter throws - the decision is null to drop the log`() {
        internal.reportFilterFailureTo = { }
        internal.setLogFilter { event ->
            event?.message = "half-redacted"
            throw RuntimeException("boom")
        }

        val (answered, decision) = filterLine(makeNativeLog("secret"))

        assertTrue(answered, "The decision block must still be called when the filter throws")
        assertNull(decision)
    }

    // A failure logged to the console from here would come back to the same filter (#51).
    @Test
    fun `filter throws on every line - each line is dropped and the failure is reported once`() {
        val reports = mutableListOf<String>()
        internal.reportFilterFailureTo = { reports += it }
        internal.setLogFilter { throw IllegalStateException("boom") }

        repeat(3) { i -> assertNull(filterLine(makeNativeLog("line $i")).second, "Line $i must be dropped") }

        assertEquals(1, reports.size)
        assertTrue("IllegalStateException" in reports.single() && "boom" !in reports.single(), reports.single())
    }

    @Test
    fun `a new filter reports its own first failure`() {
        val reports = mutableListOf<String>()
        internal.reportFilterFailureTo = { reports += it }

        internal.setLogFilter { throw IllegalStateException("first") }
        repeat(2) { filterLine(makeNativeLog()) }
        internal.setLogFilter { throw IllegalArgumentException("second") }
        repeat(2) { filterLine(makeNativeLog()) }

        assertEquals(2, reports.size)
        assertTrue("IllegalStateException" in reports[0], reports[0])
        assertTrue("IllegalArgumentException" in reports[1], reports[1])
    }

    // Each block carries its own reporter, so a filter replaced while it runs still reports its
    // failure, and the next line runs the new filter.
    @Test
    fun `a filter replaced while it runs reports through its own reporter`() {
        val reports = mutableListOf<String>()
        internal.reportFilterFailureTo = { reports += it }
        internal.setLogFilter {
            internal.setLogFilter { throw IllegalArgumentException("second") }
            throw IllegalStateException("first")
        }

        repeat(2) { filterLine(makeNativeLog()) }

        assertEquals(2, reports.size)
        assertTrue("IllegalStateException" in reports[0], reports[0])
        assertTrue("IllegalArgumentException" in reports[1], reports[1])
    }

    @Test
    fun `a throwing decision block is not reported as a filter failure`() {
        val reports = mutableListOf<String>()
        internal.reportFilterFailureTo = { reports += it }
        internal.setLogFilter { event ->
            if (event?.message == "bad") throw IllegalStateException("boom")
            event
        }

        assertNotNull(installed).invoke(makeNativeLog("good")) { throw IllegalStateException("decision") }
        assertTrue(reports.isEmpty(), reports.toString())

        filterLine(makeNativeLog("bad"))
        assertEquals(1, reports.size)
        assertTrue("IllegalStateException" in reports.single(), reports.single())
    }
}
