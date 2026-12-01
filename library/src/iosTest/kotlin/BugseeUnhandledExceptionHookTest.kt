package com.bugsee.kmp.internal

import com.bugsee.kmp.BugseeLaunchOptions
import com.bugsee.kmp.nsexception.BugseeNSException
import com.bugsee.kmp.nsexception.logKotlinCrash
import com.bugsee.kmp.nsexception.resetKotlinCrashLoggedForTest
import com.bugsee.kmp.nsexception.setBugseeUnhandledExceptionHook
import com.bugsee.kmp.nsexception.setKotlinCrashReporting
import swiftPMImport.com.bugsee.library.BugseeStatusLaunched
import swiftPMImport.com.bugsee.library.BugseeStatusLaunching
import swiftPMImport.com.bugsee.library.BugseeStatusStopped
import swiftPMImport.com.bugsee.library.BugseeStatusStopping
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.setUnhandledExceptionHook
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class BugseeUnhandledExceptionHookTest {

    private val logged = mutableListOf<BugseeNSException>()

    @BeforeTest
    fun setUp() {
        resetKotlinCrashLoggedForTest()
    }

    @AfterTest
    fun tearDown() {
        setKotlinCrashReporting(false)
        resetKotlinCrashLoggedForTest()
    }

    @Test
    fun `Kotlin crashes are reported by default`() {
        assertTrue(reportsKotlinCrashes(null))
        assertTrue(reportsKotlinCrashes(BugseeLaunchOptions()))
    }

    @Test
    fun `detectAndReportCrash false turns Kotlin crash reporting off`() {
        val options = BugseeLaunchOptions().apply { detectAndReportCrash = false }

        assertFalse(reportsKotlinCrashes(options))
    }

    // The SDK answers a launch while it is starting or running as already launched, keeping the
    // options of the running session, and refuses one while it is stopping.
    @Test
    fun `a launch applies its options only to a stopped SDK`() {
        assertTrue(launchAppliesOptions(BugseeStatusStopped))
        assertFalse(launchAppliesOptions(BugseeStatusStopping))
        assertFalse(launchAppliesOptions(BugseeStatusLaunching))
        assertFalse(launchAppliesOptions(BugseeStatusLaunched))
    }

    @Test
    fun `a relaunch applies its options only to a launched SDK`() {
        assertTrue(relaunchAppliesOptions(BugseeStatusLaunched))
        assertFalse(relaunchAppliesOptions(BugseeStatusLaunching))
        assertFalse(relaunchAppliesOptions(BugseeStatusStopping))
        assertFalse(relaunchAppliesOptions(BugseeStatusStopped))
    }

    // A second hook would wrap the first and log one Kotlin crash twice.
    @OptIn(ExperimentalNativeApi::class)
    @Test
    fun `a second install keeps the hook of the first`() {
        setBugseeUnhandledExceptionHook()
        val installed = setUnhandledExceptionHook(null)
        setUnhandledExceptionHook(installed)

        setKotlinCrashReporting(true)
        setBugseeUnhandledExceptionHook()

        assertSame(installed, setUnhandledExceptionHook(installed))
    }

    @Test
    fun `a Kotlin crash is logged while crash reporting is on`() {
        setKotlinCrashReporting(true)

        logKotlinCrash(IllegalStateException("boom")) { logged += it }

        assertEquals(1, logged.size)
        assertEquals("KmpManagedException: kotlin.IllegalStateException", logged.single().name)
        assertEquals("boom", logged.single().reason)
    }

    // With crash reporting off the SDK files a logged unhandled exception as a live crash report.
    @Test
    fun `a Kotlin crash is not logged while crash reporting is off`() {
        setKotlinCrashReporting(true)
        setKotlinCrashReporting(false)

        logKotlinCrash(IllegalStateException("boom")) { logged += it }

        assertTrue(logged.isEmpty())
    }

    @Test
    fun `only the first Kotlin crash is logged`() {
        setKotlinCrashReporting(true)

        logKotlinCrash(IllegalStateException("first")) { logged += it }
        logKotlinCrash(IllegalStateException("second")) { logged += it }

        assertEquals(listOf("first"), logged.map { it.reason })
    }

    // A throwable leaving the hook would end the process with it and skip the previous hook.
    @Test
    fun `a failure while logging stays in the hook`() {
        setKotlinCrashReporting(true)

        logKotlinCrash(IllegalStateException("boom")) { throw IllegalArgumentException("logging failed") }
    }

    @Test
    fun `a throwable whose message getter throws is still logged`() {
        setKotlinCrashReporting(true)
        val throwable = object : RuntimeException() {
            override val message: String get() = throw IllegalStateException("no message")
        }

        logKotlinCrash(throwable) { logged += it }

        assertNotNull(logged.singleOrNull())
    }
}
