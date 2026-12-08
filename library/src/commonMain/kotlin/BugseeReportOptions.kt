package com.bugsee.kmp

/**
 * Per-call options of the report that [Bugsee.upload] creates. They reach the SDKs as their
 * per-call report options (Android `ReportOptions`, iOS `BugseeReportOption…`).
 *
 * [BugseeExceptionOptions] adds the options that only [Bugsee.logException] reads.
 */
public open class BugseeReportOptions {
    /**
     * Whether the report includes the recorded video, `true` by default. `false` leaves the video
     * out of this report and keeps the rest of it, as [BugseeExtendedReport.includeVideo] does.
     */
    public var includeVideo: Boolean = true
}

/**
 * Per-call options of the report that [Bugsee.logException] files for a handled exception: those
 * of [BugseeReportOptions], and the [domain] and [skipFrames] of the exception.
 */
public class BugseeExceptionOptions : BugseeReportOptions() {
    /**
     * The exception domain, recorded with the report. `null`, the default, records none. On Android
     * the domain is also part of the report's signature, which groups reports into issues.
     */
    public var domain: String? = null

    /**
     * How many top frames of the exception's stack to leave out of the report's signature, which
     * groups reports into issues, `0` by default. A negative value counts as `0`.
     */
    public var skipFrames: Int = 0
}
