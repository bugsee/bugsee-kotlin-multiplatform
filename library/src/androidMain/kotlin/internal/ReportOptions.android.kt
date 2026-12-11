package com.bugsee.kmp.internal

import com.bugsee.library.contracts.options.ReportOptions

/**
 * The per-call options of Android SDK 7.7.0 (`ReportOptions`) for `Bugsee.upload(…, options)` and
 * `Bugsee.logException(ex, options)`: `videoIncluded` only when [includeVideo] is false (the SDK
 * includes the video by default), and the [domain] and [skipFrames] of `logException`. `upload`
 * reads only `videoIncluded`.
 *
 * The SDK reads `videoIncluded` only as a `Boolean` and `skipFrames` only as an `Integer`. A
 * negative [skipFrames] is sent as `0`, as `Bugsee.logException(ex, domain, skipFrames)` does.
 */
internal fun sdkReportOptions(
    includeVideo: Boolean,
    domain: String? = null,
    skipFrames: Int? = null
): HashMap<String, Any> {
    val options = HashMap<String, Any>(4)
    if (!includeVideo) options[ReportOptions.VideoIncluded] = false
    domain?.let { options[ReportOptions.Domain] = it }
    skipFrames?.let { options[ReportOptions.SkipFrames] = maxOf(0, it) }
    return options
}
