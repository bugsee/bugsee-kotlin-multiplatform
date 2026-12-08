package com.bugsee.kmp.internal

import swiftPMImport.com.bugsee.library.BugseeLogEventFilterBlock
import swiftPMImport.com.bugsee.library.BugseeOptions
import swiftPMImport.com.bugsee.library.BugseeReportHandlerProtocol
import swiftPMImport.com.bugsee.library.BugseeTheme
import swiftPMImport.com.bugsee.library.setWrapper
import com.bugsee.kmp.BugseeAppearance
import com.bugsee.kmp.BugseeAttachmentsProvider
import com.bugsee.kmp.BugseeDelegateWrapper
import com.bugsee.kmp.BugseeReportHandlerWrapper
import com.bugsee.kmp.BugseeWrapperAdapter
import com.bugsee.kmp.BugseeExceptionLoggingOptions
import com.bugsee.kmp.BugseeExtendedReport
import com.bugsee.kmp.BugseeExtendedReportProvider
import com.bugsee.kmp.BugseeLaunchOptions
import com.bugsee.kmp.BugseeLifecycleEventListener
import com.bugsee.kmp.BugseeLogFilter
import com.bugsee.kmp.BugseeLogLevel
import com.bugsee.kmp.BugseeNetworkEvent
import com.bugsee.kmp.BugseeNetworkFilter
import com.bugsee.kmp.BugseeNetworkSanitizer
import com.bugsee.kmp.BugseeReportFieldsFiller
import com.bugsee.kmp.BugseeReportFieldsFilter
import com.bugsee.kmp.BugseeSeverity
import com.bugsee.kmp.EventHandler
import com.bugsee.kmp.nsexception.*
import platform.Foundation.NSLock
import platform.Foundation.NSThread
import platform.UIKit.UIView
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

private typealias BugseeSDK = swiftPMImport.com.bugsee.library.Bugsee

public typealias ExtendedReport = swiftPMImport.com.bugsee.library.BugseeExtendedReport
public typealias LogLevel = swiftPMImport.com.bugsee.library.BugseeLogLevel

private const val TAG = "BugseeInternal"

/**
 * The decision the log filter gives the SDK for [nativeEvent]: the event the filter returns,
 * changed in place or not, or `null` to drop the line. A filter that throws drops the line, as the
 * SDK does, and reports its first failure through [failures].
 */
internal fun logFilterDecision(
    filter: BugseeLogFilter,
    failures: FilterFailureReporter,
    nativeEvent: swiftPMImport.com.bugsee.library.BugseeLogEvent,
): swiftPMImport.com.bugsee.library.BugseeLogEvent? =
    // Throwable: a Kotlin throwable that leaves the block terminates the app.
    try {
        filter.invoke(com.bugsee.kmp.BugseeLogEvent(nativeEvent))?.impl
    } catch (e: Throwable) {
        // Not to the console: this runs on the thread that captured the line, which can be the SDK
        // thread that reads stderr (see FilterFailureReporter).
        failures.onFailure(e)
        null
    }

/**
 * The decision the network filter gives the SDK for [nativeEvent]: the event the filter returns,
 * changed in place or not, or `null` to drop it. A filter that throws drops the event, as the SDK
 * does, and reports its first failure through [failures].
 */
internal fun networkFilterDecision(
    filter: BugseeNetworkFilter,
    failures: FilterFailureReporter,
    nativeEvent: swiftPMImport.com.bugsee.library.BugseeNetworkEvent?,
): swiftPMImport.com.bugsee.library.BugseeNetworkEvent? {
    if (nativeEvent == null) return null
    // Throwable: a Kotlin throwable that leaves the block terminates the app.
    return try {
        filter.invoke(com.bugsee.kmp.BugseeNetworkEvent(impl = nativeEvent))?.impl
    } catch (e: Throwable) {
        failures.onFailure(e)
        null
    }
}

private inline fun <T> NSLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}

public actual class BugseeInternal {
    // Where a failure of the log or network filter is reported (replaced in tests).
    internal var reportFilterFailureTo: (String) -> Unit = ::reportFilterFailure

    // Installs the SDK's log filter block, or removes it with null (replaced in tests).
    internal var installLogFilter: (BugseeLogEventFilterBlock) -> Unit = { BugseeSDK.setLogEventFilter(it) }

    public var lifecycleEventHandler: BugseeLifecycleEventListener? = null

    // The report fields filters and the attachments provider run on the SDK's report handler,
    // which is installed while any of them is set. Each setter writes its hook and installs or
    // removes the handler under reportHandlerLock, as the Android setters are @Synchronized.
    // Without it, a setter that clears a hook could install no handler after a concurrent setter
    // installed one for its hook, and that hook would not run. The handler reads the hooks
    // without the lock, so they are @Volatile: a report that runs during a setter call gets the
    // old or the new hook.
    private val reportHandlerLock = NSLock()

    // Installs the SDK's report handler, or removes it with null (replaced in tests).
    internal var installReportHandler: (BugseeReportHandlerProtocol?) -> Unit = { BugseeSDK.setReportHandler(it) }

    @Volatile
    public var attachmentsProviderHandler: BugseeAttachmentsProvider? = null
        set(value) {
            reportHandlerLock.withLock {
                field = value
                synchronizeReportHandler()
            }
        }
    @Volatile
    public var reportFieldsFiller: BugseeReportFieldsFiller? = null
        set(value) {
            reportHandlerLock.withLock {
                field = value
                synchronizeReportHandler()
            }
        }
    @Volatile
    public var reportFieldsFilter: BugseeReportFieldsFilter? = null
        set(value) {
            reportHandlerLock.withLock {
                field = value
                synchronizeReportHandler()
            }
        }

    internal val bugseeDelegate = BugseeDelegateWrapper(this)
    private val reportHandler = BugseeReportHandlerWrapper(this)

    // Called with reportHandlerLock held.
    private fun synchronizeReportHandler() {
        val needed = attachmentsProviderHandler != null || reportFieldsFiller != null || reportFieldsFilter != null
        installReportHandler(if (needed) reportHandler else null)
    }

    // Registered before launch, so the first session already carries the wrapper metadata. The
    // SDK holds it strongly; it is kept here too, as the instance this object registered.
    internal val wrapperAdapter = BugseeWrapperAdapter()

    // +sharedInstance is declared nullable but is a dispatch_once singleton that exists before
    // launch, and launchWithToken / relaunch reuse it, so the delegate set here stays attached.
    init {
        BugseeSDK.setWrapper(wrapperAdapter)
        val bugsee = BugseeSDK.sharedInstance()
        bugsee?.setDelegate(bugseeDelegate)
    }

    public actual val appearance: BugseeAppearance by lazy { BugseeAppearance() }

    // Execution control methods
    public actual fun launch(apiKey: String) {
        launch(apiKey, BugseeLaunchOptions())
    }

    public actual fun launch(apiKey: String, options: Map<String, Any>?) {
        var launchOptions: BugseeLaunchOptions? = null
        if (options != null) {
            launchOptions = BugseeLaunchOptions(options)
        }

        launch(apiKey, launchOptions)
    }

    public actual fun launch(apiKey: String, options: BugseeLaunchOptions?) {
        installKotlinCrashHook(options)
        BugseeSDK.launchWithToken(apiKey, nativeOptions(options))
    }

    public actual fun launch(apiKey: String, options: BugseeLaunchOptions?, onComplete: (Boolean) -> Unit) {
        installKotlinCrashHook(options)
        BugseeSDK.launchWithToken(apiKey, nativeOptions(options)) { started ->
            runAppCompletion("launch") { onComplete(started) }
        }
    }

    // The options launch and relaunch pass to the SDK (internal for tests).
    @Suppress("UNCHECKED_CAST")
    internal fun nativeOptions(options: BugseeLaunchOptions?): BugseeOptions? =
        options?.let { BugseeOptions.optionsFrom(it.toMap() as? Map<Any?, *>) }

    // Installs the Kotlin unhandled-exception hook before the SDK's launch or relaunch call, unless
    // the KMP options turn crash detection off (no options: on). The SDK arms its crash handling
    // inside that call, but calls its started block only once capture has started, later on the main
    // queue, so a hook installed from there would miss a Kotlin crash in between. The hook is
    // installed once per process, so an earlier launch that skipped it leaves it to a later launch or
    // relaunch. It cannot be taken out: once installed, it hands every Kotlin crash to the SDK,
    // which files none while crash reporting is off for the run (after stop(), or a relaunch with
    // detectAndReportCrash = false), since iOS SDK 7.2.0.
    private fun installKotlinCrashHook(options: BugseeLaunchOptions?) {
        if (shouldInstallUnhandledExceptionHook(options)) setBugseeUnhandledExceptionHook()
    }

    public actual fun stop() {
        BugseeSDK.stop({})
    }

    public actual fun stop(onStopped: () -> Unit) {
        BugseeSDK.stop { runAppCompletion("stop") { onStopped() } }
    }

    public actual fun relaunch() {
        relaunch(null as BugseeLaunchOptions?)
    }

    // relaunchWithDictionaryOptions is relaunchWithOptions over +[BugseeOptions optionsFrom:].
    public actual fun relaunch(options: BugseeLaunchOptions?) {
        installKotlinCrashHook(options)
        BugseeSDK.relaunchWithOptions(nativeOptions(options))
    }

    // Like launch: a raw map goes through BugseeLaunchOptions.
    public actual fun relaunch(options: Map<String, Any>?) {
        relaunch(options?.let { BugseeLaunchOptions(it) })
    }

    public actual fun relaunch(options: BugseeLaunchOptions?, onComplete: (Boolean) -> Unit) {
        installKotlinCrashHook(options)
        BugseeSDK.relaunchWithOptions(nativeOptions(options)) { relaunched ->
            runAppCompletion("relaunch") { onComplete(relaunched) }
        }
    }

    public fun getAppearance(): BugseeTheme {
        return BugseeSDK.getAppearance()
    }

    // Logging methods
    public actual fun log(message: String) {
        BugseeSDK.log(message)
    }

    public actual fun log(message: String, level: BugseeLogLevel) {
        BugseeSDK.log(message, level.getLevelLong())
    }

    public actual fun trace(traceName: String, value: Any) {
        BugseeSDK.trace(traceName, sdkValue(value))
    }

    // Event methods
    public actual fun event(eventName: String) {
        BugseeSDK.event(eventName)
    }

    public actual fun event(eventName: String, params: Map<String, Any>?) {
        @Suppress("UNCHECKED_CAST")
        BugseeSDK.event(eventName, params?.let { eventParams(it) } as Map<Any?, *>?)
    }

    // Report dialog methods
    public actual fun showReportDialog() {
        BugseeSDK.showReportDialog()
    }

    public actual fun showReportDialog(summary: String, description: String, severity: BugseeSeverity) {
        BugseeSDK.showReportDialogWithSummary(summary, description, severity.getLevelLong())
    }

    public actual fun showReportDialog(
        summary: String,
        description: String,
        severity: BugseeSeverity,
        labels: List<String>?
    ) {
        // A copy: the SDK reads the labels only when the report has been opened, later, on main.
        BugseeSDK.showReportDialogWithSummary(
            summary,
            description,
            severity.getLevelLong(),
            labels?.toList()
        )
    }

    public actual fun upload(summary: String, description: String, severity: BugseeSeverity) {
        BugseeSDK.uploadWithSummary(summary, description, severity.getLevelLong())
    }

    public actual fun upload(
        summary: String,
        description: String,
        severity: BugseeSeverity,
        labels: List<String>?
    ) {
        BugseeSDK.uploadWithSummary(summary, description, severity.getLevelLong(), labels)
    }

    public actual fun upload(
        summary: String,
        description: String,
        severity: BugseeSeverity,
        labels: List<String>?,
        includeVideo: Boolean
    ) {
        if (includeVideo) {
            upload(summary, description, severity, labels)
            return
        }
        BugseeSDK.uploadWithSummary(
            summary,
            description,
            severity.getLevelLong(),
            labels,
            sdkReportOptions(includeVideo = false)
        )
    }

    // Exception logging methods
    public actual fun logException(ex: Throwable) {
        BugseeSDK.logException(BugseeNSException(ex), null)
    }

    // iOS SDK 7 reads the domain, skipFrames and includeVideo; labels and custom merging rules have
    // no equivalent (labels can be added to the report in a report handler).
    public actual fun logException(ex: Throwable, options: BugseeExceptionLoggingOptions?) {
        if (options == null) {
            logException(ex)
            return
        }

        if (options.labels != null) {
            Logger.d(TAG, "logException: labels are not supported by the iOS SDK — ignored")
        }
        BugseeSDK.logException(
            BugseeNSException(ex),
            options = sdkReportOptions(options.includeVideo, options.exceptionDomain, options.rules.skipFrames),
            completion = null
        )
    }

    // Privacy control methods
    public actual fun pause() {
        BugseeSDK.startBlackout()
    }

    public actual fun resume() {
        BugseeSDK.endBlackout()
    }

    // Filter and listener methods
    public actual fun setNetworkEventFilter(filter: BugseeNetworkFilter?) {
        if (filter == null) {
            BugseeSDK.setNetworkEventFilter(null)
            return
        }
        BugseeSDK.setNetworkEventFilter(networkFilterBlock(filter))
    }

    /**
     * The block given to the SDK as the network filter: [filter]'s decision (see
     * [networkFilterDecision]), with a reporter of this filter's own failures.
     */
    internal fun networkFilterBlock(filter: BugseeNetworkFilter): swiftPMImport.com.bugsee.library.BugseeNetworkEventFilterBlock {
        val failures = FilterFailureReporter(SdkFilter.Network, reportFilterFailureTo)
        return { nativeEvent, completionHandler ->
            val decision = networkFilterDecision(filter, failures, nativeEvent)
            try {
                completionHandler?.invoke(decision)
            } catch (e: Throwable) {
                // The SDK's callback, not the app's filter, so it is not reported as a filter failure.
                Logger.e("BugseeInternal", "networkFilter completionHandler threw", e)
            }
        }
    }

    public actual val defaultNetworkSanitizer: BugseeNetworkSanitizer = DefaultNetworkSanitizer

    // The SDK sends a console line through a log filter only while one is set, so the block is
    // installed only while a filter is set: without one, lines skip the filter path (a decision with
    // a deadline per line, and a call into Kotlin on the thread that reads stdout and stderr). The
    // SDK has one log filter slot: this replaces a block the app set with +setLogEventFilter:, and
    // null removes it.
    public actual fun setLogFilter(filter: BugseeLogFilter?) {
        installLogFilter(filter?.let { logFilterBlock(it) })
    }

    /**
     * The block given to the SDK as the log filter: [filter]'s decision (see [logFilterDecision]),
     * with a reporter of this filter's own failures.
     */
    internal fun logFilterBlock(filter: BugseeLogFilter): BugseeLogEventFilterBlock {
        val failures = FilterFailureReporter(SdkFilter.Log, reportFilterFailureTo)
        return { nativeEvent, completionHandler ->
            val decision = nativeEvent?.let { logFilterDecision(filter, failures, it) }
            try {
                completionHandler?.invoke(decision)
            } catch (ignored: Throwable) {
                // The SDK's callback, not the app's filter, so it is not reported as a filter failure.
                // Kept from crossing the Obj-C boundary, and not logged to the console from this thread.
            }
        }
    }

    public actual fun setLifecycleEventsListener(listener: BugseeLifecycleEventListener?) {
        lifecycleEventHandler = listener
    }

    // User identification
    public actual fun setUserIdentifier(userIdentifier: String?) {
        val value = UserIdentifierPolicy.forSet(userIdentifier)
        if (value == null) {
            BugseeSDK.clearUserIdentifier()
        } else {
            BugseeSDK.setUserIdentifier(value)
        }
    }

    public actual fun getUserIdentifier(): String? {
        return UserIdentifierPolicy.forGet(BugseeSDK.getUserIdentifier())
    }

    public actual fun clearUserIdentifier() {
        BugseeSDK.clearUserIdentifier()
    }

    // Attribute methods
    public actual fun setAttribute(name: String, value: Any) {
        val sdkValue = attributeValue(name, value) ?: return
        BugseeSDK.setAttribute(name, sdkValue)
    }

    public actual fun clearAttribute(name: String) {
        BugseeSDK.clearAttribute(name)
    }

    public actual fun getAttribute(name: String): Any? {
        return BugseeSDK.getAttribute(name)
    }

    public actual fun clearAllAttributes() {
        BugseeSDK.clearAllAttributes()
    }

    // Report attachments provider
    public actual fun setReportAttachmentsProvider(provider: BugseeAttachmentsProvider?) {
        attachmentsProviderHandler = provider
    }


    // Control methods
    public actual fun deleteCollectedDataOnDevice(deletionEventListener: EventHandler<Boolean>?) {
        BugseeSDK.deleteCollectedDataOnDevice { success ->
            try {
                deletionEventListener?.invoke(success)
            } catch (e: Throwable) {
                Logger.e("BugseeInternal", "deleteCollectedDataOnDevice: the listener threw", e)
            }
        }
    }

    // Extended report methods
    @OptIn(ExperimentalAtomicApi::class)
    public actual fun createReport(provider: BugseeExtendedReportProvider, onNotCreated: (() -> Unit)?) {
        fun deliver(nativeReport: ExtendedReport?) {
            try {
                if (nativeReport != null) {
                    provider.invoke(BugseeExtendedReport(nativeReport))
                } else {
                    Logger.w(
                        "BugseeInternal",
                        "createReport: the SDK created no report (Bugsee is not launched, launching or stopping, " +
                            "or the report could not be prepared); the provider is not called"
                    )
                    onNotCreated?.invoke()
                }
            } catch (e: Throwable) {
                Logger.e("BugseeInternal", "createReport: a callback threw", e)
            }
        }

        // The SDK calls back on the main thread, except while Bugsee is not launched: then it calls
        // completion(nil) at once, on the calling thread, before this returns (Bugsee.m,
        // createReportWithCompletion:). That call is moved to the main queue, so the callbacks
        // always run on the main thread after this returns, as on Android.
        val returned = AtomicBoolean(false)
        BugseeSDK.createReportWithCompletion { nativeReport ->
            if (returned.load() && NSThread.isMainThread) {
                deliver(nativeReport)
            } else {
                dispatch_async(dispatch_get_main_queue()) { deliver(nativeReport) }
            }
        }
        returned.store(true)
    }

    // Report fields filter
    public actual fun setReportFieldsPreFilter(filler: BugseeReportFieldsFiller?) {
        reportFieldsFiller = filler
    }

    public actual fun setReportFieldsPostFilter(filter: BugseeReportFieldsFilter?) {
        reportFieldsFilter = filter
    }

    // View hierarchy capture
    public actual fun captureViewHierarchy() {
        BugseeSDK.captureViewHierarchy()
    }

    public actual fun upload(report: BugseeExtendedReport) {
        BugseeSDK.uploadReport(report.underlyingReport)
    }

    // Security methods
    // Secure view methods
    public actual fun addSecureView(view: Any?) {
        if (view is UIView) {
            BugseeSDK.addSecureView(view)
        } else {
            Logger.e("BugseeInternal", unsupportedSecureViewMessage("addSecureView", view))
        }
    }

    public actual fun removeSecureView(view: Any?) {
        if (view is UIView) {
            BugseeSDK.removeSecureView(view)
        } else {
            Logger.e("BugseeInternal", unsupportedSecureViewMessage("removeSecureView", view))
        }
    }

    public actual fun isLaunched(): Boolean {
        return BugseeSDK.sharedInstance()?.launched ?: false
    }
}

/** The KMP unhandled-exception hook follows [BugseeLaunchOptions.detectAndReportCrash] (default on). */
internal fun shouldInstallUnhandledExceptionHook(options: BugseeLaunchOptions?): Boolean =
    options?.detectAndReportCrash ?: true

/** The error logged for a secure view that is not a `UIView`; an anonymous class has no simple name. */
internal fun unsupportedSecureViewMessage(method: String, view: Any?): String =
    "$method: expected platform.UIKit.UIView on iOS, " +
        "got ${view?.let { it::class.simpleName ?: "(anonymous)" } ?: "null"} — ignoring"

// The SDK's sanitizer is a stateless singleton that works in any SDK state; it is looked up on each
// call, as the SDK's own filter example does.
private object DefaultNetworkSanitizer : BugseeNetworkSanitizer {
    override fun sanitize(event: BugseeNetworkEvent) {
        BugseeSDK.defaultNetworkSanitizer().sanitize(event.impl)
    }
}
