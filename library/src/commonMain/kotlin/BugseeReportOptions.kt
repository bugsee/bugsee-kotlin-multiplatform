package com.bugsee.kmp

/**
 * Per-call options of the report that [Bugsee.upload] creates. They reach the SDKs as their
 * per-call report options (Android `ReportOptions`, iOS `BugseeReportOption…`), of which `upload`
 * reads only the video one. [Bugsee.logException] takes [BugseeExceptionOptions].
 */
public class BugseeReportOptions {
    /**
     * Whether the report includes the recorded video, `true` by default. `false` leaves the video
     * out of this report and keeps the rest of it, as [BugseeExtendedReport.includeVideo] does.
     */
    public var includeVideo: Boolean = true
}

/**
 * Per-call options of the report that [Bugsee.logException] files for a handled exception. They
 * reach the SDKs as their per-call report options (Android `ReportOptions`, iOS
 * `BugseeReportOption…`).
 */
public class BugseeExceptionOptions {
    /**
     * The exception domain, recorded with the report. `null`, the default, records none. On Android
     * the domain is also part of the report's signature, which groups reports into issues.
     */
    public var domain: String? = null

    /**
     * How many top frames of the stack recorded for the report to leave out of its signature, which
     * groups reports into issues, `0` by default. A negative value counts as `0`.
     */
    public var skipFrames: Int = 0

    /**
     * Whether the report includes the recorded video, `true` by default. `false` leaves the video
     * out of this report and keeps the rest of it, as [BugseeExtendedReport.includeVideo] does.
     */
    public var includeVideo: Boolean = true
}
