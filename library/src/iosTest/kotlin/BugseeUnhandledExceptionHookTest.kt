package com.bugsee.kmp.internal

import com.bugsee.kmp.BugseeLaunchOptions
import com.bugsee.kmp.nsexception.BugseeNSException
import com.bugsee.kmp.nsexception.logKotlinCrash
import com.bugsee.kmp.nsexception.resetKotlinCrashLoggedForTest
import com.bugsee.kmp.nsexception.setBugseeUnhandledExceptionHook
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
        resetKotlinCrashLoggedForTest()
    }

    @Test
    fun `the hook is installed by default`() {
        assertTrue(shouldInstallUnhandledExceptionHook(null))
        assertTrue(shouldInstallUnhandledExceptionHook(BugseeLaunchOptions()))
    }

    @Test
    fun `detectAndReportCrash false skips the hook`() {
        val options = BugseeLaunchOptions().apply { detectAndReportCrash = false }

        assertFalse(shouldInstallUnhandledExceptionHook(options))
    }

    // Every launch and relaunch with crash detection on asks for the hook; a second one would wrap
    // the first and log one Kotlin crash twice.
    @OptIn(ExperimentalNativeApi::class)
    @Test
    fun `a second install keeps the hook of the first`() {
        setBugseeUnhandledExceptionHook()
        val installed = setUnhandledExceptionHook(null)
        setUnhandledExceptionHook(installed)

        setBugseeUnhandledExceptionHook()

        assertSame(installed, setUnhandledExceptionHook(installed))
    }

    @Test
    fun `a Kotlin crash is logged as a KmpManagedException`() {
        logKotlinCrash(IllegalStateException("boom")) { logged += it }

        assertEquals(1, logged.size)
        assertEquals("KmpManagedException: kotlin.IllegalStateException", logged.single().name)
        assertEquals("boom", logged.single().reason)
    }

    @Test
    fun `only the first Kotlin crash is logged`() {
        logKotlinCrash(IllegalStateException("first")) { logged += it }
        logKotlinCrash(IllegalStateException("second")) { logged += it }

        assertEquals(listOf("first"), logged.map { it.reason })
    }

    // A throwable leaving the hook would end the process with it and skip the previous hook.
    @Test
    fun `a failure while logging stays in the hook`() {
        logKotlinCrash(IllegalStateException("boom")) { throw IllegalArgumentException("logging failed") }
    }

    @Test
    fun `a throwable whose message getter throws is still logged`() {
        val throwable = object : RuntimeException() {
            override val message: String get() = throw IllegalStateException("no message")
        }

        logKotlinCrash(throwable) { logged += it }

        assertNotNull(logged.singleOrNull())
    }
}
