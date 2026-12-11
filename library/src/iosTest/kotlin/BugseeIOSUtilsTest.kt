package com.bugsee.kmp

import swiftPMImport.com.bugsee.library.BugseeLifecycleEventType
import swiftPMImport.com.bugsee.library.BugseeNetworkType as NativeNetworkType
import swiftPMImport.com.bugsee.library.BugseeNetworkEvent as NativeNetworkEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BugseeIOSUtilsTest {

    // --- convertLogLevel (KMP to ULong) ---

    @Test
    fun `convertLogLevel to ULong - Error maps to 1`() {
        assertEquals(1uL, BugseeIOSUtils.convertLogLevel(BugseeLogLevel.Error))
    }

    @Test
    fun `convertLogLevel to ULong - Warning maps to 2`() {
        assertEquals(2uL, BugseeIOSUtils.convertLogLevel(BugseeLogLevel.Warning))
    }

    @Test
    fun `convertLogLevel to ULong - Info maps to 3`() {
        assertEquals(3uL, BugseeIOSUtils.convertLogLevel(BugseeLogLevel.Info))
    }

    @Test
    fun `convertLogLevel to ULong - Debug maps to 4`() {
        assertEquals(4uL, BugseeIOSUtils.convertLogLevel(BugseeLogLevel.Debug))
    }

    @Test
    fun `convertLogLevel to ULong - Verbose maps to 5`() {
        assertEquals(5uL, BugseeIOSUtils.convertLogLevel(BugseeLogLevel.Verbose))
    }

    // --- convertLogLevel (ULong to KMP) ---

    @Test
    fun `convertLogLevel from ULong - known values`() {
        assertEquals(BugseeLogLevel.Error, BugseeIOSUtils.convertLogLevel(1uL))
        assertEquals(BugseeLogLevel.Warning, BugseeIOSUtils.convertLogLevel(2uL))
        assertEquals(BugseeLogLevel.Info, BugseeIOSUtils.convertLogLevel(3uL))
        assertEquals(BugseeLogLevel.Debug, BugseeIOSUtils.convertLogLevel(4uL))
        assertEquals(BugseeLogLevel.Verbose, BugseeIOSUtils.convertLogLevel(5uL))
    }

    @Test
    fun `convertLogLevel from ULong - unknown value defaults to Info`() {
        assertEquals(BugseeLogLevel.Info, BugseeIOSUtils.convertLogLevel(0uL))
        assertEquals(BugseeLogLevel.Info, BugseeIOSUtils.convertLogLevel(6uL))
        assertEquals(BugseeLogLevel.Info, BugseeIOSUtils.convertLogLevel(99uL))
        assertEquals(BugseeLogLevel.Info, BugseeIOSUtils.convertLogLevel(ULong.MAX_VALUE))
    }

    @Test
    fun `convertLogLevel - round trip preserves all values`() {
        for (level in BugseeLogLevel.entries) {
            val ulong = BugseeIOSUtils.convertLogLevel(level)
            val roundTrip = BugseeIOSUtils.convertLogLevel(ulong)
            assertEquals(level, roundTrip, "Round trip failed for $level")
        }
    }

    // --- convertNetworkEventStage ---

    @Test
    fun `convertNetworkEventStage - known strings`() {
        assertEquals(BugseeNetworkEventStage.Before, BugseeIOSUtils.convertNetworkEventStage("before", http))
        assertEquals(BugseeNetworkEventStage.Complete, BugseeIOSUtils.convertNetworkEventStage("complete", http))
        assertEquals(BugseeNetworkEventStage.Cancel, BugseeIOSUtils.convertNetworkEventStage("cancel", http))
        assertEquals(BugseeNetworkEventStage.Errors, BugseeIOSUtils.convertNetworkEventStage("error", http))
    }

    @Test
    fun `convertNetworkEventStage - unknown string defaults to Before`() {
        assertEquals(BugseeNetworkEventStage.Before, BugseeIOSUtils.convertNetworkEventStage("unknown", http))
        assertEquals(BugseeNetworkEventStage.Before, BugseeIOSUtils.convertNetworkEventStage("", http))
        assertEquals(BugseeNetworkEventStage.Before, BugseeIOSUtils.convertNetworkEventStage("BEFORE", http))
        assertEquals(BugseeNetworkEventStage.Before, BugseeIOSUtils.convertNetworkEventStage("redirect", http))
    }

    // #65: the SDK's WebSocket event types used to map to Before, and a WebSocket error to Errors.
    @Test
    fun `convertNetworkEventStage - every WebSocket event is WebSocket`() {
        for (type in listOf("open", "send", "message", "close", "error")) {
            assertEquals(
                BugseeNetworkEventStage.WebSocket,
                BugseeIOSUtils.convertNetworkEventStage(type, NativeNetworkType.BugseeWebSocket),
                type
            )
        }
    }

    @Test
    fun `network event stage follows the native event's network type`() {
        val socketError = NativeNetworkEvent().apply {
            type = NativeNetworkType.BugseeWebSocket
            bugseeNetworkEventType = "error"
        }
        val httpError = NativeNetworkEvent().apply {
            type = NativeNetworkType.BugseeNetwork
            bugseeNetworkEventType = "error"
        }
        assertEquals(BugseeNetworkEventStage.WebSocket, BugseeNetworkEvent(socketError).stage)
        assertEquals(BugseeNetworkEventStage.Errors, BugseeNetworkEvent(httpError).stage)
    }

    private val http = NativeNetworkType.BugseeNetwork

    // --- convertLifecycleEvent ---

    @Test
    fun `convertLifecycleEvent - maps the SDK 7 events by name`() {
        assertEquals(BugseeLifecycleEvent.Launched, BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventLaunched))
        assertEquals(BugseeLifecycleEvent.Stopped, BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventStopped))
        assertEquals(BugseeLifecycleEvent.Paused, BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventBlackoutStarted))
        assertEquals(BugseeLifecycleEvent.Resumed, BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventBlackoutEnded))
        assertEquals(
            BugseeLifecycleEvent.ReportUploadFailed,
            BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventReportUploadFailed)
        )
    }

    @Test
    fun `convertLifecycleEvent - an event without a 0_1_x counterpart is dropped`() {
        assertNull(BugseeIOSUtils.convertLifecycleEvent(BugseeLifecycleEventType.BugseeLifecycleEventReportAssemblyFailed))
    }
}
