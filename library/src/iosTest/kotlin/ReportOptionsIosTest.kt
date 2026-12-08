package com.bugsee.kmp

import com.bugsee.kmp.internal.ExtendedReport
import com.bugsee.kmp.internal.sdkReportOptions
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSJSONSerialization
import platform.Foundation.NSJSONWritingSortedKeys
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.numberWithBool
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The per-call report options passed to iOS SDK 7.2.0 for includeVideo, domain and skipFrames. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class ReportOptionsIosTest {

    /**
     * The options as Objective-C receives them, written as JSON: NSJSONSerialization writes a
     * `CFBoolean`, the only boolean the SDK accepts for `videoIncluded`, as `false`, and any other
     * number, such as a converted Kotlin `false`, as `0`.
     */
    private fun json(options: Map<Any?, *>): String {
        val data = NSJSONSerialization.dataWithJSONObject(options, NSJSONWritingSortedKeys, null)!!
        return NSString.create(data = data, encoding = NSUTF8StringEncoding).toString()
    }

    @Test
    fun `with the video included no option is set`() {
        assertEquals("{}", json(sdkReportOptions(includeVideo = true)))
    }

    @Test
    fun `without the video videoIncluded is the CFBoolean false the SDK reads`() {
        assertEquals("""{"videoIncluded":false}""", json(sdkReportOptions(includeVideo = false)))
    }

    @Test
    fun `the domain and skipFrames of logException are passed and skipFrames is a number`() {
        assertEquals(
            """{"domain":"Domain","skipFrames":2,"videoIncluded":false}""",
            json(sdkReportOptions(includeVideo = false, domain = "Domain", skipFrames = 2))
        )
        assertEquals("""{"skipFrames":0}""", json(sdkReportOptions(includeVideo = true, skipFrames = 0)))
    }

    @Test
    fun `a false put into a Kotlin map would not be a CFBoolean`() {
        // Why sdkReportOptions builds the dictionary with Core Foundation.
        assertEquals("""{"videoIncluded":0}""", json(mapOf("videoIncluded" to false)))
        assertEquals("""{"videoIncluded":0}""", json(mapOf("videoIncluded" to NSNumber.numberWithBool(false))))
    }

    @Test
    fun `includeVideo of an extended report is the SDK report's videoIncluded`() {
        val native = ExtendedReport()
        val report = BugseeExtendedReport(native)

        assertTrue(report.includeVideo)
        report.includeVideo = false
        assertFalse(native.videoIncluded)
        assertFalse(report.includeVideo)
        report.includeVideo = true
        assertTrue(native.videoIncluded)
    }
}
