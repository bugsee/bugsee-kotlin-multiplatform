package com.bugsee.kmp.internal

import com.bugsee.kmp.Bugsee
import com.bugsee.kmp.BugseeExtendedReport
import com.bugsee.kmp.BugseeLaunchOptions
import com.bugsee.kmp.BugseeLogLevel
import com.bugsee.kmp.BugseeOptions
import com.bugsee.kmp.BugseeReportOptions
import com.bugsee.kmp.BugseeSeverity
import com.bugsee.kmp.applicationContext
import com.bugsee.library.contracts.options.IssueSeverity
import com.bugsee.library.contracts.options.LogLevel
import com.bugsee.library.contracts.options.ReportOptions
import com.bugsee.library.contracts.reporting.Report
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.ArgumentMatchers.isNull
import org.mockito.MockedStatic
import org.mockito.Mockito.mock
import org.mockito.Mockito.mockStatic
import org.mockito.Mockito.never
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.Serializable
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Each public method of the Android actual calls the native SDK method it should, with the
 * arguments converted (#76). `BugseeInternalAndroidSdkCallsTest` covers logException,
 * deleteCollectedDataOnDevice and the secure views; the filter, listener and report-handler
 * wiring have their own tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BugseeInternalAndroidNativeCallsTest {
    private var savedContext = applicationContext

    @Before
    fun setContext() {
        savedContext = applicationContext
        applicationContext = RuntimeEnvironment.getApplication()
    }

    @After
    fun restore() {
        applicationContext = savedContext
    }

    private fun withSdk(block: (MockedStatic<com.bugsee.library.Bugsee>, BugseeInternal) -> Unit) {
        mockStatic(com.bugsee.library.Bugsee::class.java).use { sdk -> block(sdk, BugseeInternal()) }
    }

    @Suppress("UNCHECKED_CAST")
    private fun mapCaptor(): ArgumentCaptor<Map<String, Serializable>> =
        ArgumentCaptor.forClass(Map::class.java) as ArgumentCaptor<Map<String, Serializable>>

    // --- launch, stop, relaunch ---

    @Test
    fun `launch with the token only uses the SDK's token overload`() = withSdk { sdk, bugsee ->
        bugsee.launch("token")

        sdk.verify { com.bugsee.library.Bugsee.launch("token") }
    }

    @Test
    fun `launch with options passes the context and the options as a map`() = withSdk { sdk, bugsee ->
        val map = mapCaptor()

        bugsee.launch("token", BugseeLaunchOptions().apply { duration = 45 })

        sdk.verify { com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), map.capture()) }
        assertEquals(45, map.value[BugseeOptions.Duration])
    }

    @Test
    fun `launch with a raw map goes through BugseeLaunchOptions`() = withSdk { sdk, bugsee ->
        val map = mapCaptor()

        bugsee.launch("token", mapOf(BugseeOptions.Duration to 30L))

        sdk.verify { com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), map.capture()) }
        assertEquals(30, map.value[BugseeOptions.Duration])
    }

    @Test
    fun `stop and relaunch use the SDK's plain overloads`() = withSdk { sdk, bugsee ->
        bugsee.stop()
        sdk.verify { com.bugsee.library.Bugsee.stop() }
        sdk.verify({ com.bugsee.library.Bugsee.relaunch() }, never())

        bugsee.relaunch()
        sdk.verify { com.bugsee.library.Bugsee.relaunch() }
        sdk.verify { com.bugsee.library.Bugsee.stop() }
    }

    // No options: an empty map, which the SDK reads as the defaults, as it reads null.
    @Test
    fun `launch and relaunch without options pass an empty map`() = withSdk { sdk, bugsee ->
        bugsee.launch("token", null as BugseeLaunchOptions?)
        bugsee.launch("raw", null as Map<String, Any>?)
        bugsee.relaunch(null as BugseeLaunchOptions?)
        bugsee.relaunch(null as Map<String, Any>?)

        val empty = hashMapOf<String, Serializable>()
        sdk.verify { com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("token"), eq(empty)) }
        sdk.verify { com.bugsee.library.Bugsee.launch(eq(applicationContext), eq("raw"), eq(empty)) }
        sdk.verify({ com.bugsee.library.Bugsee.relaunch(eq(empty)) }, org.mockito.Mockito.times(2))
    }

    @Test
    fun `relaunch with options or a raw map passes the options as a map`() = withSdk { sdk, bugsee ->
        val maps = mapCaptor()

        bugsee.relaunch(BugseeLaunchOptions().apply { duration = 20 })
        bugsee.relaunch(mapOf(BugseeOptions.Duration to 25))

        sdk.verify({ com.bugsee.library.Bugsee.relaunch(maps.capture()) }, org.mockito.Mockito.times(2))
        assertEquals(listOf<Any?>(20, 25), maps.allValues.map { it[BugseeOptions.Duration] })
    }

    // --- logging, traces, events ---

    @Test
    fun `log passes the message, and each level as the SDK's`() = withSdk { sdk, bugsee ->
        bugsee.log("plain")
        val levels = mapOf(
            BugseeLogLevel.Verbose to LogLevel.Verbose,
            BugseeLogLevel.Debug to LogLevel.Debug,
            BugseeLogLevel.Info to LogLevel.Info,
            BugseeLogLevel.Warning to LogLevel.Warning,
            BugseeLogLevel.Error to LogLevel.Error,
        )
        assertEquals(BugseeLogLevel.entries.toSet(), levels.keys)
        levels.keys.forEach { bugsee.log("at ${it.name}", it) }

        sdk.verify { com.bugsee.library.Bugsee.log("plain") }
        levels.forEach { (kmp, native) -> sdk.verify { com.bugsee.library.Bugsee.log("at ${kmp.name}", native) } }
    }

    // SdkValuesAndroidTest covers the conversions themselves.
    @Test
    fun `trace passes the name and the value`() = withSdk { sdk, bugsee ->
        bugsee.trace("count", 3)
        bugsee.trace("items", listOf("a", "b"))

        sdk.verify { com.bugsee.library.Bugsee.trace("count", 3) }
        sdk.verify { com.bugsee.library.Bugsee.trace("items", listOf("a", "b")) }
    }

    @Test
    fun `event passes the name, and its params as a map`() = withSdk { sdk, bugsee ->
        bugsee.event("opened")
        bugsee.event("closed", null)
        bugsee.event("bought", mapOf("price" to 10, "currency" to "EUR"))

        sdk.verify { com.bugsee.library.Bugsee.event("opened") }
        sdk.verify { com.bugsee.library.Bugsee.event("closed") }
        sdk.verify {
            com.bugsee.library.Bugsee.event(eq("bought"), eq(hashMapOf<String, Any>("price" to 10, "currency" to "EUR")))
        }
    }

    // --- report dialog and upload ---

    private val severities = mapOf(
        BugseeSeverity.VeryLow to IssueSeverity.VeryLow,
        BugseeSeverity.Medium to IssueSeverity.Medium,
        BugseeSeverity.High to IssueSeverity.High,
        BugseeSeverity.Critical to IssueSeverity.Critical,
        BugseeSeverity.Blocker to IssueSeverity.Blocker,
    )

    @Test
    fun `showReportDialog passes each severity and the labels`() = withSdk { sdk, bugsee ->
        assertEquals(BugseeSeverity.entries.toSet(), severities.keys)
        bugsee.showReportDialog()
        severities.keys.forEach { bugsee.showReportDialog("s ${it.name}", "d", it) }
        bugsee.showReportDialog("labelled", "d", BugseeSeverity.High, listOf("a", "b"))
        bugsee.showReportDialog("no labels", "d", BugseeSeverity.High, null)

        sdk.verify { com.bugsee.library.Bugsee.showReportDialog() }
        severities.forEach { (kmp, native) ->
            sdk.verify { com.bugsee.library.Bugsee.showReportDialog("s ${kmp.name}", "d", native) }
        }
        sdk.verify {
            com.bugsee.library.Bugsee.showReportDialog("labelled", "d", IssueSeverity.High, arrayListOf("a", "b"))
        }
        sdk.verify { com.bugsee.library.Bugsee.showReportDialog("no labels", "d", IssueSeverity.High) }
    }

    @Test
    fun `upload passes each severity and the labels`() = withSdk { sdk, bugsee ->
        severities.keys.forEach { bugsee.upload("s ${it.name}", "d", it) }
        bugsee.upload("labelled", "d", BugseeSeverity.Critical, listOf("a"))
        bugsee.upload("no labels", "d", BugseeSeverity.Critical, null)

        severities.forEach { (kmp, native) ->
            sdk.verify { com.bugsee.library.Bugsee.upload("s ${kmp.name}", "d", native) }
        }
        sdk.verify { com.bugsee.library.Bugsee.upload("labelled", "d", IssueSeverity.Critical, arrayListOf("a")) }
        sdk.verify { com.bugsee.library.Bugsee.upload("no labels", "d", IssueSeverity.Critical) }
    }

    @Test
    fun `upload with includeVideo true uses the overloads without options`() = withSdk { sdk, bugsee ->
        bugsee.upload("labelled", "d", BugseeSeverity.High, listOf("a"), BugseeReportOptions())
        bugsee.upload("no labels", "d", BugseeSeverity.High, null, BugseeReportOptions())

        sdk.verify { com.bugsee.library.Bugsee.upload("labelled", "d", IssueSeverity.High, arrayListOf("a")) }
        sdk.verify { com.bugsee.library.Bugsee.upload("no labels", "d", IssueSeverity.High) }
        sdk.verify(
            { com.bugsee.library.Bugsee.upload(anyString(), anyString(), any(), any(), any()) },
            never()
        )
    }

    @Test
    fun `upload with includeVideo false passes videoIncluded false in the options`() = withSdk { sdk, bugsee ->
        val options = BugseeReportOptions().apply { includeVideo = false }
        bugsee.upload("labelled", "d", BugseeSeverity.Critical, listOf("v"), options)
        bugsee.upload("no labels", "d", BugseeSeverity.Critical, null, options)

        val noVideo = hashMapOf<String, Any>(ReportOptions.VideoIncluded to false)
        sdk.verify {
            com.bugsee.library.Bugsee.upload("labelled", "d", IssueSeverity.Critical, arrayListOf("v"), noVideo)
        }
        sdk.verify {
            com.bugsee.library.Bugsee.upload(eq("no labels"), eq("d"), eq(IssueSeverity.Critical), isNull(), eq(noVideo))
        }
    }

    @Suppress("DEPRECATION")
    @Test
    fun `deprecated upload with includeVideo passes the same options`() = withSdk { sdk, _ ->
        Bugsee.upload("no video", "d", BugseeSeverity.Critical, listOf("v"), false)
        Bugsee.upload("video", "d", BugseeSeverity.Critical, listOf("v"), true)

        sdk.verify {
            com.bugsee.library.Bugsee.upload(
                "no video", "d", IssueSeverity.Critical, arrayListOf("v"),
                hashMapOf<String, Any>(ReportOptions.VideoIncluded to false)
            )
        }
        sdk.verify { com.bugsee.library.Bugsee.upload("video", "d", IssueSeverity.Critical, arrayListOf("v")) }
    }

    @Test
    fun `upload of an extended report passes its native report`() = withSdk { sdk, bugsee ->
        val report = mock(Report::class.java)

        bugsee.upload(BugseeExtendedReport(report))

        sdk.verify { com.bugsee.library.Bugsee.upload(report) }
    }

    @Test
    fun `includeVideo of an extended report is the SDK report's videoIncluded`() = withSdk { sdk, bugsee ->
        val report = mock(Report::class.java)
        val kmpReport = BugseeExtendedReport(report)
        `when`(report.isVideoIncluded).thenReturn(false)
        assertFalse(kmpReport.includeVideo)
        `when`(report.isVideoIncluded).thenReturn(true)
        assertTrue(kmpReport.includeVideo)

        // The stub still returns true, as the SDK does when it ignores a change after submit: the
        // getter reads the SDK report, not a copy.
        kmpReport.includeVideo = false
        verify(report).isVideoIncluded = false
        assertTrue(kmpReport.includeVideo)

        kmpReport.includeVideo = true
        verify(report).isVideoIncluded = true

        bugsee.upload(kmpReport)
        sdk.verify { com.bugsee.library.Bugsee.upload(report) }
    }

    // --- control, status, view hierarchy ---

    @Test
    fun `pause and resume start and end the blackout`() = withSdk { sdk, bugsee ->
        bugsee.pause()
        sdk.verify { com.bugsee.library.Bugsee.startBlackout() }
        sdk.verify({ com.bugsee.library.Bugsee.endBlackout() }, never())

        bugsee.resume()
        sdk.verify { com.bugsee.library.Bugsee.endBlackout() }
        sdk.verify { com.bugsee.library.Bugsee.startBlackout() }
    }

    @Test
    fun `isLaunched returns the SDK's launched state`() = withSdk { sdk, bugsee ->
        sdk.`when`<Boolean> { com.bugsee.library.Bugsee.getLaunched() }.thenReturn(true)
        assertTrue(bugsee.isLaunched())

        sdk.`when`<Boolean> { com.bugsee.library.Bugsee.getLaunched() }.thenReturn(false)
        assertEquals(false, bugsee.isLaunched())
    }

    @Test
    fun `captureViewHierarchy calls the SDK`() = withSdk { sdk, bugsee ->
        bugsee.captureViewHierarchy()

        sdk.verify { com.bugsee.library.Bugsee.captureViewHierarchy() }
    }

    // --- user identifier and attributes ---

    @Test
    fun `setUserIdentifier sets a value and clears for null or empty`() = withSdk { sdk, bugsee ->
        bugsee.setUserIdentifier("user@example.com")
        bugsee.setUserIdentifier(null)
        bugsee.setUserIdentifier("")
        bugsee.clearUserIdentifier()

        sdk.verify { com.bugsee.library.Bugsee.setUserIdentifier("user@example.com") }
        sdk.verify({ com.bugsee.library.Bugsee.clearUserIdentifier() }, org.mockito.Mockito.times(3))
        sdk.verify({ com.bugsee.library.Bugsee.setUserIdentifier("") }, never())
        sdk.verify({ com.bugsee.library.Bugsee.setUserIdentifier(null) }, never())
    }

    @Test
    fun `attributes go to the SDK's attribute methods`() = withSdk { sdk, bugsee ->
        sdk.`when`<Any> { com.bugsee.library.Bugsee.getAttribute("plan") }.thenReturn("pro")

        bugsee.setAttribute("plan", "pro")
        bugsee.setAttribute("seats", 3)
        val read = bugsee.getAttribute("plan")
        bugsee.clearAttribute("plan")
        bugsee.clearAllAttributes()

        sdk.verify { com.bugsee.library.Bugsee.setAttribute("plan", "pro") }
        sdk.verify { com.bugsee.library.Bugsee.setAttribute("seats", 3) }
        assertEquals("pro", read)
        sdk.verify { com.bugsee.library.Bugsee.clearAttribute("plan") }
        sdk.verify { com.bugsee.library.Bugsee.clearAllAttributes() }
        sdk.verify({ com.bugsee.library.Bugsee.setAttribute(anyString(), any(Serializable::class.java)) }, org.mockito.Mockito.times(2))
    }

    // --- clearing filters, the listener and the report hooks ---

    @Test
    fun `null clears the network filter, the log filter and the lifecycle listener`() = withSdk { sdk, bugsee ->
        bugsee.setNetworkEventFilter(null)
        bugsee.setLogFilter(null)
        bugsee.setLifecycleEventsListener(null)

        sdk.verify { com.bugsee.library.Bugsee.setNetworkEventFilter(null) }
        sdk.verify { com.bugsee.library.Bugsee.setLogEventFilter(null) }
        sdk.verify { com.bugsee.library.Bugsee.setLifecycleEventsListener(null) }
    }

    @Test
    fun `the report handler is removed only once every report hook is cleared`() = withSdk { sdk, bugsee ->
        bugsee.setReportAttachmentsProvider { emptyList() }
        bugsee.setReportFieldsPreFilter { }
        bugsee.setReportFieldsPostFilter { it }

        bugsee.setReportAttachmentsProvider(null)
        bugsee.setReportFieldsPreFilter(null)
        sdk.verify({ com.bugsee.library.Bugsee.setReportHandler(null) }, never())

        bugsee.setReportFieldsPostFilter(null)
        sdk.verify { com.bugsee.library.Bugsee.setReportHandler(null) }
    }
}
