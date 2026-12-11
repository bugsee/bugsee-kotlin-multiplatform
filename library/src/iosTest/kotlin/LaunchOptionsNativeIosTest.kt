package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import swiftPMImport.com.bugsee.library.BugseeFrameRateLow
import swiftPMImport.com.bugsee.library.BugseeSeverityCritical
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import swiftPMImport.com.bugsee.library.BugseeOptions as NativeOptions

/**
 * The launch options KMP sends reach the iOS SDK's options object as they were set (#76):
 * `+[BugseeOptions optionsFrom:]` is what launch and relaunch pass them through.
 */
class LaunchOptionsNativeIosTest {

    private fun native(options: BugseeLaunchOptions): NativeOptions =
        assertNotNull(BugseeInternal().nativeOptions(options))

    // -dictionary holds every option that is a property of the SDK's options object, the defaults
    // included, as Kotlin values. It also keeps any key it was given, known or not, so it cannot tell
    // whether the SDK knows a key: the option manifests, generated from the SDK, ensure that.
    private fun NativeOptions.value(key: String): Any? = assertNotNull(dictionary())[key]

    private fun NativeOptions.number(key: String): Number =
        assertNotNull(value(key) as? Number, "no number for $key: ${value(key)}")

    @Test
    fun `values of each type reach the native options`() {
        val options = BugseeLaunchOptions().apply {
            duration = 45
            captureLogs = false
            performanceSampleRate = 0.25f
            captureVideoFrameRate = BugseeFrameRate.Low
            reportingDefaultBugPriority = BugseeSeverity.Critical
        }

        val native = native(options)

        assertEquals(45, native.number(BugseeOptions.Duration).toInt())
        assertEquals(false, native.value(BugseeOptions.CaptureLogs))
        assertEquals(0.25f, native.number(BugseeOptions.PerformanceSampleRate).toFloat())
        assertEquals(BugseeFrameRateLow.toLong(), native.number(BugseeOptions.CaptureVideoFrameRate).toLong())
        assertEquals(BugseeSeverityCritical.toLong(), native.number(BugseeOptions.ReportingDefaultBugPriority).toLong())
    }

    // Shows only that the key and the value survive the conversion to the SDK's dictionary.
    @Test
    fun `a custom option reaches the native options`() {
        val options = BugseeLaunchOptions().apply { setCustomOption("com.bugsee.option.kmp76.custom", "value") }

        assertEquals("value", native(options).value("com.bugsee.option.kmp76.custom"))
    }
}
