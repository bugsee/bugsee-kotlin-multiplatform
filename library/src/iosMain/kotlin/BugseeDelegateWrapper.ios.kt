package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal
import com.bugsee.kmp.internal.describeThrowable
import platform.darwin.NSObject
import kotlin.native.ref.WeakReference

// Only the lifecycle events go through the delegate. The report fields filters and the
// attachments provider run on the report handler (BugseeReportHandlerWrapper): the wrapper must
// not implement bugseeAddFieldsBeforeReportCreated, whose fields iOS SDK 7 puts in place of the
// ones passed to showReportDialog. The log filter is a block given to +setLogEventFilter: while
// one is set (BugseeInternal.setLogFilter): the wrapper must not implement bugseeFilterLog:, which
// the SDK takes as a filter that is always set.
internal class BugseeDelegateWrapper(bugseeInternal: BugseeInternal) : NSObject(), swiftPMImport.com.bugsee.library.BugseeDelegateProtocol {
    private val weakBugseeInternal: WeakReference<BugseeInternal> = WeakReference(bugseeInternal)

    // Throwable: a Kotlin throwable that leaves a method called from Objective-C terminates the
    // app, and an Error (TODO(), AssertionError) is not an Exception.
    override fun bugseeLifecycleEvent(eventType: swiftPMImport.com.bugsee.library.BugseeLifecycleEventType) {
        try {
            val bugseeInternal = weakBugseeInternal.get()
            if (bugseeInternal != null) {
                // Capture the lifecycle event handler to avoid race conditions
                val lifecycleEventHandler = bugseeInternal.lifecycleEventHandler
                val kmpEventType = BugseeIOSUtils.convertLifecycleEvent(eventType)
                if (lifecycleEventHandler != null && kmpEventType != null) {
                    lifecycleEventHandler.invoke(kmpEventType)
                }
            }
        } catch (e: Throwable) {
            try {
                Bugsee.log(
                    "BugseeDelegateWrapper: the lifecycle events listener threw ${describeThrowable(e)}",
                    BugseeLogLevel.Warning
                )
            } catch (ignored: Throwable) {
            }
        }
    }
}
