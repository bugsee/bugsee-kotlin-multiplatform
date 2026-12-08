package com.bugsee.kmp

import com.bugsee.kmp.internal.BugseeInternal

public object Bugsee {
    private val bugseeInternal = BugseeInternal()

    /**
     * Launches Bugsee with the app token [apiKey].
     *
     * On iOS, call it on the main thread. If it is called on another thread, the iOS SDK reads
     * UIKit state on that thread, which Main Thread Checker reports. While the app is not in the
     * background, the SDK then runs the rest of the launch on the main thread and blocks the
     * calling thread until that part is done. If the main thread waits for the calling thread at
     * that moment, the app hangs, for example when the main thread runs
     * `runBlocking { withContext(Dispatchers.Default) { Bugsee.launch(token) } }`.
     *
     * The launch is asynchronous, and a launch made while a stop is in progress does not happen: see
     * the overload with `onComplete`.
     */
    public fun launch(apiKey: String) {
        bugseeInternal.launch(apiKey)
    }

    /**
     * Launches Bugsee with the app token [apiKey] and the launch [options], keyed by
     * [BugseeOptions].
     *
     * On iOS, call it on the main thread, for the reason given on `launch(apiKey)`.
     */
    public fun launch(apiKey: String, options: Map<String, Any>?) {
        bugseeInternal.launch(apiKey, options)
    }

    /**
     * Launches Bugsee with the app token [apiKey] and the launch [options].
     *
     * On iOS, call it on the main thread, for the reason given on `launch(apiKey)`.
     */
    public fun launch(apiKey: String, options: BugseeLaunchOptions?) {
        bugseeInternal.launch(apiKey, options)
    }

    /**
     * Launches Bugsee with the app token [apiKey] and the launch [options], and calls [onComplete]
     * once, with whether the SDK accepted the launch.
     *
     * The launch is asynchronous. `true` means accepted, not that capture is up: the
     * [BugseeLifecycleEvent.Launched] event (see [setLifecycleEventsListener]) tells that. A launch
     * while Bugsee is launched or launching is `true` too; the running session goes on, and [options]
     * are ignored. `false` means the launch did not happen, for example the token is empty, Bugsee is
     * stopping, the launch failed, or a [stop] cancelled it.
     *
     * On iOS a launch made before the app is active, as in
     * `application(_:didFinishLaunchingWithOptions:)`, waits until the app becomes active and is
     * `true` at once; what happens to it later does not reach [onComplete]. Another launch before
     * then replaces its options.
     *
     * To launch again after [stop], launch from its `onStopped`. A launch made while a stop is
     * running is refused. On iOS `stop()` starts later, on the main thread, so a launch made right
     * after it can still find Bugsee launched: it is `true`, and the stop then runs.
     *
     * When the launch is refused or needs no start (Bugsee is already launched, or on iOS the launch
     * waits for the app), [onComplete] runs on the calling thread before this call returns.
     * Otherwise it runs later: on iOS on the main thread, on Android on the calling thread's Looper (a
     * thread of the SDK when the calling thread has none). Do not block the main thread waiting for
     * it, which hangs, and do not block in it: on Android it can run while the SDK holds its
     * lifecycle lock. A throwable it throws is logged.
     *
     * On iOS, call it on the main thread, for the reason given on `launch(apiKey)`.
     */
    public fun launch(apiKey: String, options: BugseeLaunchOptions?, onComplete: (launched: Boolean) -> Unit) {
        bugseeInternal.launch(apiKey, options, onComplete)
    }

    /** Stops Bugsee. The stop is asynchronous: see the overload with `onStopped`. */
    public fun stop() {
        bugseeInternal.stop()
    }

    /**
     * Stops Bugsee and calls [onStopped] once the stop has completed. To launch again, launch from
     * [onStopped].
     *
     * On iOS [onStopped] runs later on the main thread, also when Bugsee is already stopped. On
     * Android it runs on the calling thread before this call returns when Bugsee is already
     * stopped, and otherwise on another thread when the stop completes. Do not block the main thread
     * waiting for it, and do not block in it. A throwable it throws is logged.
     */
    public fun stop(onStopped: () -> Unit) {
        bugseeInternal.stop(onStopped)
    }

    /** Relaunches Bugsee with the default options. Asynchronous: see the overload with `onComplete`. */
    public fun relaunch() {
        bugseeInternal.relaunch()
    }

    /**
     * Relaunches Bugsee with [options], which replace the current ones; `null` for the defaults.
     * Asynchronous: see the overload with `onComplete`.
     */
    public fun relaunch(options: BugseeLaunchOptions?) {
        bugseeInternal.relaunch(options)
    }

    /**
     * Relaunches Bugsee with [options], which replace the current ones; `null` for the defaults.
     * Asynchronous: see the overload with `onComplete`.
     */
    public fun relaunch(options: Map<String, Any>?) {
        bugseeInternal.relaunch(options)
    }

    /**
     * Relaunches Bugsee with [options], `null` for the defaults, and calls [onComplete] once, with
     * whether it relaunched.
     *
     * The options replace the current ones; they are not merged: an option you don't set takes its
     * default, not the value the running session has.
     *
     * `false` means the relaunch did not happen, for example Bugsee is stopped, is still launching
     * or is stopping, its launch failed, or a [stop] cancelled it. A relaunch made while
     * another one is in progress joins it: [onComplete] gets that relaunch's result, and [options]
     * are ignored.
     *
     * When the relaunch is refused, [onComplete] runs on the calling thread before this call
     * returns. Otherwise it runs later: on iOS on the main thread, on Android on another thread. Do
     * not block the main thread waiting for it, and do not block in it. A throwable it throws is
     * logged.
     */
    public fun relaunch(options: BugseeLaunchOptions?, onComplete: (relaunched: Boolean) -> Unit) {
        bugseeInternal.relaunch(options, onComplete)
    }

    // Logging methods
    /**
     * Writes [message] to the session's Bugsee log. The log filter ([setLogFilter]) does not see
     * it.
     *
     * What is sent right after [launch], before capture has started, can be lost. On iOS `log`,
     * [trace] and [event] can be dropped until capture has started, which the
     * [BugseeLifecycleEvent.Launched] event follows; on Android [trace] is dropped in that window,
     * while `log` and [event] are kept.
     */
    public fun log(message: String) {
        bugseeInternal.log(message)
    }

    /** Writes [message] at [level] to the session's Bugsee log; see `log(message)`. */
    public fun log(message: String, level: BugseeLogLevel) {
        bugseeInternal.log(message, level)
    }

    /**
     * Records [value] as the trace [traceName]. The value is a String, a Boolean, a finite number,
     * or an array, a collection or a map with String keys of such values, at any depth; arrays and
     * collections are recorded as lists. Any other value, NaN and infinity included, and a map key
     * that is not a String, is recorded as its `toString()`, taken during the call. Arrays and
     * collections are copied during the call, so changing them later does not change the trace.
     *
     * A date is recorded as an ISO 8601 string in UTC, such as `2026-01-31T09:30:00.250Z`: a
     * `kotlin.time.Instant` as its `toString()`, a `java.util.Date` on Android and an `NSDate` on iOS
     * to the millisecond. On Android a `BigDecimal` or a `BigInteger` is recorded as an exact number.
     * On iOS `NSData`, `NSURL` and `NSNull` are recorded as the SDK writes them, and the SDK records a
     * Boolean as `1` or `0`.
     *
     * A trace recorded right after [launch], before capture has started, is lost: see
     * `log(message)`.
     */
    public fun trace(traceName: String, value: Any) {
        bugseeInternal.trace(traceName, value)
    }

    // Event methods
    /**
     * Records the event [eventName]. On iOS an event recorded right after [launch], before capture
     * has started, is lost: see `log(message)`.
     */
    public fun event(eventName: String) {
        bugseeInternal.event(eventName)
    }

    /**
     * Records the event [eventName] with [params], whose values are recorded as [trace] records a
     * value. On iOS an event recorded right after [launch] can be lost, as `event(eventName)` says.
     */
    public fun event(eventName: String, params: Map<String, Any>?) {
        bugseeInternal.event(eventName, params)
    }

    // Report dialog methods
    public fun showReportDialog() {
        bugseeInternal.showReportDialog()
    }

    public fun showReportDialog(summary: String, description: String, severity: BugseeSeverity) {
        bugseeInternal.showReportDialog(summary, description, severity)
    }

    public fun showReportDialog(summary: String, description: String, severity: BugseeSeverity, labels: List<String>?) {
        bugseeInternal.showReportDialog(summary, description, severity, labels)
    }

    // Upload methods
    public fun upload(summary: String,
                      description: String,
                      severity: BugseeSeverity) {
        bugseeInternal.upload(summary, description, severity)
    }

    public fun upload(summary: String,
                      description: String,
                      severity: BugseeSeverity,
                      labels: List<String>?) {
        bugseeInternal.upload(summary, description, severity, labels)
    }

    /**
     * Uploads a report as the overload without [options] does, with the per-call [options] of
     * this report, such as [BugseeReportOptions.includeVideo].
     */
    public fun upload(summary: String,
                      description: String,
                      severity: BugseeSeverity,
                      labels: List<String>?,
                      options: BugseeReportOptions) {
        bugseeInternal.upload(summary, description, severity, labels, options)
    }

    /** Uploads a report with [BugseeReportOptions.includeVideo] set to [includeVideo]. */
    @Deprecated(
        "Use upload(summary, description, severity, labels, options) with BugseeReportOptions.",
        ReplaceWith(
            "upload(summary, description, severity, labels, BugseeReportOptions().also { it.includeVideo = includeVideo })",
            "com.bugsee.kmp.BugseeReportOptions"
        )
    )
    public fun upload(summary: String,
                      description: String,
                      severity: BugseeSeverity,
                      labels: List<String>?,
                      includeVideo: Boolean) {
        upload(summary, description, severity, labels, BugseeReportOptions().also { it.includeVideo = includeVideo })
    }

    // Exception logging methods
    /** Files a report for the handled exception [ex]. On the iOS simulator the iOS SDK files nothing. */
    public fun logException(ex: Throwable) {
        bugseeInternal.logException(ex)
    }

    /**
     * Files a report for the handled exception [ex], with the per-call [options] of this report. On
     * the iOS simulator the iOS SDK files nothing.
     */
    public fun logException(ex: Throwable, options: BugseeExceptionOptions) {
        bugseeInternal.logException(ex, options)
    }

    /**
     * Files a report for [ex] with the [BugseeExceptionOptions] the SDKs can take from [options]
     * (see [BugseeExceptionLoggingOptions]). `null` logs it as [logException] without options does.
     */
    @Deprecated("Use logException(ex, BugseeExceptionOptions), or logException(ex) for null options.")
    @Suppress("DEPRECATION")
    public fun logException(ex: Throwable, options: BugseeExceptionLoggingOptions?) {
        if (options == null) {
            logException(ex)
            return
        }
        logException(ex, options.toExceptionOptions())
    }

    // Lifecycle methods
    public fun pause() {
        bugseeInternal.pause()
    }

    public fun resume() {
        bugseeInternal.resume()
    }

    // Secure view methods
    /**
     * Hides [view] in the recorded video. On Android it is an `android.view.View` or an AndroidX
     * fragment (`androidx.fragment.app.Fragment`), whose view is hidden; on iOS a `UIView`. Anything
     * else, including `null`, is ignored, and an error is logged.
     */
    public fun addSecureView(view: Any?) {
        bugseeInternal.addSecureView(view)
    }

    /** Stops hiding [view], added with [addSecureView]. It takes the same types. */
    public fun removeSecureView(view: Any?) {
        bugseeInternal.removeSecureView(view)
    }

    // Filter and listener methods

    /**
     * Sets the filter of the network events Bugsee captures, replacing the previous one; `null`
     * removes it. Return the event, changed or not, to keep it, or `null` to drop it. If the filter
     * throws, the event is dropped, as the SDKs do, and the first failure of this filter is written
     * once to the Bugsee log and the console, with the exception's class only.
     *
     * **A network filter turns off the SDK's built-in redaction of network events**
     * ([BugseeLaunchOptions.captureNetworkUseDefaultSanitizer]). While a filter is set, the
     * `Authorization` and `Cookie` headers, `token` query values and `password` body fields are
     * recorded as they are, unless the filter redacts them. To keep the built-in redaction, run
     * [defaultNetworkSanitizer] in the filter, then your own changes:
     * ```
     * Bugsee.setNetworkEventFilter { event ->
     *     event?.let { Bugsee.defaultNetworkSanitizer.sanitize(it) }
     *     // your own redaction
     *     event
     * }
     * ```
     *
     * Keep the filter fast. On iOS it runs for a request's [BugseeNetworkEventStage.Before] event
     * on the thread that calls `resume()` on the request's `NSURLSessionTask`, before the request
     * starts.
     *
     * Bugsee keeps a strong reference to it until you replace it or pass `null`, so don't capture
     * an Activity, a view controller or a view in it.
     */
    public fun setNetworkEventFilter(filter: BugseeNetworkFilter?) {
        bugseeInternal.setNetworkEventFilter(filter)
    }

    /**
     * The SDK's built-in network sanitizer: the redaction of captured network events while no
     * network filter is set and [BugseeLaunchOptions.captureNetworkUseDefaultSanitizer] is on. It
     * redacts the values of known sensitive keys in the URL query, in headers (`Authorization`,
     * `Cookie` and the like) and in JSON bodies. On Android it also removes `user:password@` from
     * the URL and redacts the error texts.
     *
     * Call it from the network filter to keep that redaction (see [setNetworkEventFilter]). The
     * sanitizer does not depend on the SDK state, so it works before [launch] and after [stop].
     */
    public val defaultNetworkSanitizer: BugseeNetworkSanitizer
        get() = bugseeInternal.defaultNetworkSanitizer

    /**
     * Sets the filter of the console lines Bugsee captures (logcat on Android, stdout and stderr on
     * iOS), replacing the previous one; `null` removes it. Return the event, changed or not, to keep
     * the line, or `null` to drop it. Lines logged with [log] are not filtered.
     *
     * Don't write to the console from the filter (`println`, `NSLog`, `android.util.Log`): Bugsee
     * captures that line too and passes it to the filter again. If the filter throws, the line is
     * dropped, as the SDKs do, and the first failure of this filter is written once to the Bugsee
     * log and the console, with the exception's class only.
     *
     * Bugsee keeps a strong reference to it until you replace it or pass `null`, so don't capture
     * an Activity, a view controller or a view in it.
     */
    public fun setLogFilter(filter: BugseeLogFilter?) {
        bugseeInternal.setLogFilter(filter)
    }

    /**
     * Sets [listener], which gets Bugsee's lifecycle events, replacing the previous one; `null`
     * removes it. Set it before [launch]: on Android an event goes to the listener set when the
     * event happens, so a listener set later misses the launch's events.
     *
     * On iOS the listener runs on the main thread. On Android it runs on a background thread of the
     * SDK that also finishes reports, so return quickly: a listener that blocks delays reports.
     *
     * Bugsee keeps a strong reference to it until you replace it or pass `null`, so don't capture
     * an Activity, a view controller or a view in it.
     */
    public fun setLifecycleEventsListener(listener: BugseeLifecycleEventListener?) {
        bugseeInternal.setLifecycleEventsListener(listener)
    }

    // User identification

    /**
     * Sets the user identifier attached to every report from now on. The native SDK keeps it
     * across app restarts. If it is an email address, the server may link the reports to that
     * user's account. `null` or an empty string clears it, as [clearUserIdentifier] does.
     *
     * The email field of the report dialog edits the same value: what the user enters there
     * replaces the identifier, and clearing the field clears it.
     */
    public fun setUserIdentifier(userIdentifier: String?) {
        bugseeInternal.setUserIdentifier(userIdentifier)
    }

    /**
     * Returns the current user identifier: the last one set with [setUserIdentifier] or entered
     * in the report dialog's email field, or `null` if none is set.
     */
    public fun getUserIdentifier(): String? {
        return bugseeInternal.getUserIdentifier()
    }

    /** Clears the user identifier, so later reports are not associated with any user. */
    public fun clearUserIdentifier() {
        bugseeInternal.clearUserIdentifier()
    }

    // Attribute methods
    /**
     * Sets the attribute [name] to [value], a String, a Boolean or a finite number. A value of any
     * other type, including a collection, and NaN or infinity, is not set, and an error is logged.
     *
     * Byte, Short, UByte and UShort values are stored as Int, UInt and ULong values as Long; a ULong
     * above `Long.MAX_VALUE` is not set. A Double that does not fit a Float, such as `1e39` or
     * `1e-50`, is not set either, and an error is logged: the Android SDK stores a Double as a Float,
     * so it would drop such a value or record it as `-Infinity` or 0. On Android reports get the
     * Float, and so does [getAttribute] after a restart. On iOS [getAttribute] returns a Boolean as a
     * Byte, `1` or `0`.
     */
    public fun setAttribute(name: String, value: Any) {
        bugseeInternal.setAttribute(name, value)
    }

    public fun clearAttribute(name: String) {
        bugseeInternal.clearAttribute(name)
    }

    public fun getAttribute(name: String): Any? {
        return bugseeInternal.getAttribute(name)
    }

    public fun clearAllAttributes() {
        bugseeInternal.clearAllAttributes()
    }

    // Report attachments provider
    /**
     * Sets [provider], which returns attachments to add to a report after it is created, or removes
     * it with `null`. An attachment named like one the report already has is not added.
     *
     * The provider and the report fields filters ([setReportFieldsPreFilter],
     * [setReportFieldsPostFilter]) run on a background thread of the SDK, not the main thread, on
     * both platforms. To touch the UI, post that work to the main thread and return without waiting
     * for it.
     * - On Android, only when the SDK cannot get its thread while it handles a crash does it call
     *   them on the thread that finishes the report, which can be the main thread.
     * - On iOS, for a report the running app raises, they run one at a time across reports, so keep
     *   them short: one that blocks holds back the others. The SDK waits for them at most
     *   30 seconds, then goes on without the changes they make later, and skips a call that could
     *   not start within that time. They also run for a hang, while the main thread is blocked: one
     *   that waits for the main thread then waits out its 30 seconds. For a report of a crash or an
     *   abnormal exit, which iOS creates on the next launch, they get about 3 seconds, and they can
     *   run at the same time as the hooks of another report.
     *
     * Set the provider and the report fields filters before [launch]. The report of a crash in the
     * previous run is finished during the launch, with the hooks set at that moment; on Android the
     * pre-filter of a Java crash already ran in the crashed process. Bugsee keeps a strong
     * reference to each hook until you replace it or pass `null`, so don't capture an Activity, a
     * view controller or a view in it.
     *
     * A report holds at most 5 attachments, counting those added with
     * [BugseeExtendedReport.addAttachment], each of at most 3 MB (3 145 728 bytes). An attachment
     * over 3 MB is not added, and a warning is logged; a file over 3 MB is not read in full. On iOS
     * an empty attachment is not added either, with a warning. An attachment past the fifth is
     * dropped by the SDK: on Android an error is logged for it, on iOS the SDK logs it to the
     * console.
     */
    public fun setReportAttachmentsProvider(provider: BugseeAttachmentsProvider?) {
        bugseeInternal.setReportAttachmentsProvider(provider)
    }

    // Data management
    /**
     * Deletes the data Bugsee collected on the device: the recorded capture and the reports not
     * sent yet. Call it while Bugsee is stopped: before [launch], from the `onStopped` of [stop],
     * or after the [BugseeLifecycleEvent.Stopped] event. [stop] is asynchronous, so right after it
     * returns Bugsee is still stopping. While Bugsee is launching, launched or stopping, nothing is
     * deleted and [deletionEventListener] gets `false`. The listener runs on the main thread and
     * gets `true` when everything was deleted. Attributes and the user identifier are kept. On iOS
     * it also deletes crash data the SDK has not yet made into a report.
     */
    public fun deleteCollectedDataOnDevice(deletionEventListener: EventHandler<Boolean>?) {
        bugseeInternal.deleteCollectedDataOnDevice(deletionEventListener)
    }

    // Status methods
    /**
     * Returns whether Bugsee is launched: `false` while it is stopped, launching or stopping. The
     * SDK launches in the background, so right after [launch] returns it is still `false`, until
     * the launch completes.
     */
    public fun isLaunched(): Boolean {
        return bugseeInternal.isLaunched()
    }

    // Extended report methods
    /**
     * Creates a report from the current session and passes it to [provider], which can change it
     * and send it with [upload]. On both platforms the callbacks run on the main thread, always after
     * this call returns.
     *
     * The SDK creates no report while [isLaunched] is `false` (Bugsee is stopped, launching or
     * stopping), or when it cannot prepare one: then [provider] is not called and a warning is
     * logged. Use the overload with `onNotCreated` or [createReportOrNull] to learn about it.
     *
     * Upload every report you create: a report you don't upload is never sent. On Android the SDK
     * keeps it in memory until the app exits and deletes its data on the next launch. On iOS its
     * data stays on the device until [deleteCollectedDataOnDevice].
     */
    public fun createReport(provider: BugseeExtendedReportProvider) {
        bugseeInternal.createReport(provider, null)
    }

    /**
     * Like [createReport], and calls [onNotCreated] instead of [provider] when the SDK creates no
     * report: while [isLaunched] is `false` (Bugsee is stopped, launching or stopping), or when it
     * cannot prepare one.
     */
    public fun createReport(provider: BugseeExtendedReportProvider, onNotCreated: () -> Unit) {
        bugseeInternal.createReport(provider, onNotCreated)
    }

    /**
     * Like [createReport] with a single callback: [provider] gets the report, or `null` when the SDK
     * creates none: while [isLaunched] is `false` (Bugsee is stopped, launching or stopping), or
     * when it cannot prepare one.
     */
    public fun createReportOrNull(provider: EventHandler<BugseeExtendedReport?>) {
        bugseeInternal.createReport(provider = { provider(it) }, onNotCreated = { provider(null) })
    }

    /**
     * Sends [report], a report from [createReport]. On Android it sends nothing while [isLaunched]
     * is `false` (Bugsee is stopped, launching or stopping), and the SDK logs a warning. That
     * includes a report created before [stop] and uploaded while Bugsee is stopped.
     */
    public fun upload(report: BugseeExtendedReport) {
        bugseeInternal.upload(report)
    }

    // Report fields filter
    /**
     * Sets [filler], which can change the fields of a report before the report is created, or
     * removes it with `null`. [setReportAttachmentsProvider] describes the threads it runs on, and
     * why to set it before [launch].
     *
     * For a report from [createReport], Android runs it before the provider gets the report, so the
     * provider sees its changes and can overwrite them. iOS runs it in [upload], after the
     * provider's changes, and can overwrite those.
     */
    public fun setReportFieldsPreFilter(filler: BugseeReportFieldsFiller?) {
        bugseeInternal.setReportFieldsPreFilter(filler)
    }

    /**
     * Sets [filter], which gets the fields of a report after the report is created and returns the
     * fields to keep, or removes it with `null`. [setReportAttachmentsProvider] describes the
     * threads it runs on, and why to set it before [launch].
     */
    public fun setReportFieldsPostFilter(filter: BugseeReportFieldsFilter?) {
        bugseeInternal.setReportFieldsPostFilter(filter)
    }

    // View hierarchy capture
    public fun captureViewHierarchy() {
        bugseeInternal.captureViewHierarchy()
    }

    // Appearance access
    public val appearance: BugseeAppearance
        get() = bugseeInternal.appearance
}