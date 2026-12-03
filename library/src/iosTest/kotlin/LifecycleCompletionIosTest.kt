package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import platform.Foundation.NSDate
import platform.Foundation.NSRunLoop
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.runUntilDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The completion overloads of launch, stop and relaunch, against the iOS SDK, which is never
 * launched in these tests (#74).
 */
class LifecycleCompletionIosTest {

    private fun runMainLoopUntil(condition: () -> Boolean) {
        repeat(100) {
            if (condition()) return
            NSRunLoop.mainRunLoop.runUntilDate(NSDate.dateWithTimeIntervalSinceNow(0.05))
        }
    }

    // The SDK refuses an empty token before launchWithToken returns.
    @Test
    fun `launch with an empty token completes with false`() {
        val results = mutableListOf<Boolean>()

        BugseeInternal().launch("", null) { results += it }

        assertEquals(listOf(false), results)
    }

    @Test
    fun `relaunch before launch completes with false`() {
        val results = mutableListOf<Boolean>()

        BugseeInternal().relaunch(null as BugseeLaunchOptions?) { results += it }
        runMainLoopUntil { results.isNotEmpty() }

        assertEquals(listOf(false), results)
    }

    @Test
    fun `stop while stopped completes on the main thread`() {
        val onMain = mutableListOf<Boolean>()

        BugseeInternal().stop { onMain += NSThread.isMainThread }
        runMainLoopUntil { onMain.isNotEmpty() }

        assertEquals(listOf(true), onMain)
    }

    // A Kotlin throwable that left the block would terminate the app in the SDK.
    @Test
    fun `a throwing completion does not escape`() {
        var stopped = false
        val bugseeInternal = BugseeInternal()

        bugseeInternal.launch("", null) { error("launch") }
        bugseeInternal.relaunch(null as BugseeLaunchOptions?) { error("relaunch") }
        bugseeInternal.stop { stopped = true; error("stop") }
        runMainLoopUntil { stopped }

        assertTrue(stopped)
    }
}
