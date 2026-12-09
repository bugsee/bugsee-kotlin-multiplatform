package com.bugsee.kmp

import com.bugsee.kmp.internal.Logger
import kotlin.collections.set

/**
 * The options of [Bugsee.logException] in 0.1.x. The SDKs 7 read only [exceptionDomain],
 * [MergingRules.skipFrames] and [includeVideo], which [BugseeExceptionOptions] has as `domain`,
 * `skipFrames` and `includeVideo`. [labels] and the custom merging rules are ignored.
 */
@Deprecated(
    "Use BugseeExceptionOptions: exceptionDomain is domain, rules.skipFrames is skipFrames. " +
        "The SDKs ignore labels and custom merging rules; add labels with a report fields filter."
)
public class BugseeExceptionLoggingOptions {
    public var exceptionDomain: String? = null

    /**
     * Whether the report includes the recorded video, `true` by default. `false` leaves the video
     * out of this report and keeps the rest of it, as [BugseeExtendedReport.includeVideo] does.
     */
    public var includeVideo: Boolean = true

    /** Ignored: the SDKs 7 take no labels with an exception. A debug message is logged. */
    public var labels: ArrayList<String>? = null
    public val rules: MergingRules = MergingRules()

    public class MergingRules {
        private val rules: HashMap<String, Any?> = HashMap()

        public var skipFrames: Int
            get() = rules["skipFrames"] as? Int ?: 0
            set(value) {
                rules["skipFrames"] = value
            }

        /** Ignored by the SDKs 7, except `skipFrames`, which is [skipFrames]. */
        public fun setCustomOption(key: String, value: Any?) {
            rules[key] = value
        }

        public fun getCustomOption(key: String): Any? {
            return rules[key]
        }

        public fun toMap(): Map<String, Any?> {
            return rules
        }
    }
}

// Logged under the tag of the platform BugseeInternal classes.
private const val TAG = "BugseeInternal"

/** The [BugseeExceptionOptions] the SDKs 7 can take from these 0.1.x options. */
@Suppress("DEPRECATION")
internal fun BugseeExceptionLoggingOptions.toExceptionOptions(): BugseeExceptionOptions {
    if (labels != null) {
        Logger.d(TAG, "logException: labels are not supported by the native SDKs — ignored")
    }
    val legacy = this
    return BugseeExceptionOptions().apply {
        domain = legacy.exceptionDomain
        skipFrames = legacy.rules.skipFrames
        includeVideo = legacy.includeVideo
    }
}
