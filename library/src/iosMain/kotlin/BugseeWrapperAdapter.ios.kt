package com.bugsee.kmp

import com.bugsee.kmp.internal.compose.ComposeViewHierarchy
import platform.Foundation.NSThread
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import swiftPMImport.com.bugsee.library.BGSDataRequestResultCallbackProtocol
import swiftPMImport.com.bugsee.library.BugseeWrapperProtocol

/** What answers the SDK's "vh" request. Tests substitute one that throws. */
internal var viewHierarchyCapture: () -> String? = { ComposeViewHierarchy.captureJson() }

/** The SDK's view hierarchy data type (BGSManagedHierarchyDataType; Android: ViewHierarchyBuilder). */
private const val VIEW_HIERARCHY = "vh"

/**
 * Describes this library to iOS SDK 7 through `+[Bugsee setWrapper:]` (the `Bugsee.SPI`
 * submodule), the SDK's channel for cross-platform wrappers. The SDK attaches the type, version,
 * build and context to the session as `sdk.wrapper`, the same data the Android SDK gets from the
 * Android `BugseeWrapperAdapter`. It reads the legacy `wrapper_info` launch option only when no
 * adapter is registered.
 *
 * Only the metadata and the required data-request callback are implemented; the callback answers
 * the view hierarchy request ("vh") with the Compose tree on screen (ComposeViewHierarchy). The
 * optional parts of the protocol (report handler, lifecycle events, secure rectangles, data
 * channel) are not used, and the SDK checks for each before calling it.
 */
internal class BugseeWrapperAdapter : NSObject(), BugseeWrapperProtocol {
    override fun wrapperType(): String = BugseeWrapperInfo.TYPE

    override fun wrapperVersion(): String = BugseeWrapperInfo.version

    override fun wrapperBuild(): String = BugseeWrapperInfo.build

    override fun context(): Map<Any?, *> = mapOf("runtime" to BugseeWrapperInfo.runtime)

    // The SDK asks a wrapper for data of its own runtime by type. "vh": the Compose tree on screen,
    // see ComposeViewHierarchy. Nothing here may throw back into the SDK: a Kotlin exception that
    // reaches Objective-C terminates the app. So the capture runs under a catch-all, whatever it
    // throws (IrLinkageError when the app's Compose internals differ from the ones this library
    // was compiled against, past the capture's own fallback), and the callback is answered once.
    override fun requestDataWithType(dataType: String, callback: BGSDataRequestResultCallbackProtocol) {
        if (dataType != VIEW_HIERARCHY) {
            callback.onResult(null)
            return
        }
        // The SDK asks on the main thread, the only one Compose's tree may be read on. Should it
        // not, the answer is taken there; the SDK accepts it on any thread within its timeout.
        if (NSThread.isMainThread) {
            answerViewHierarchy(callback)
        } else {
            dispatch_async(dispatch_get_main_queue()) { answerViewHierarchy(callback) }
        }
    }

    private fun answerViewHierarchy(callback: BGSDataRequestResultCallbackProtocol) {
        val tree = try {
            viewHierarchyCapture()
        } catch (t: Throwable) {
            null
        }
        callback.onResult(tree)
    }
}
