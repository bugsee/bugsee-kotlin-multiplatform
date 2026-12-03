package com.bugsee.kmp

public class BugseeAttachment private constructor(
    public val name: String,
    public val filePath: String?,
    public val data: ByteArray?
) {
    public companion object {
        public fun create(name: String, data: ByteArray): BugseeAttachment {
            return BugseeAttachment(name, null, data)
        }

        /**
         * An attachment read from [filePath] when it is added to a report: an absolute path or a
         * `file://` URI; on Android also a `content://` URI or `file:///android_asset/<path>`. The
         * URI that Compose Resources' `Res.getUri()` returns for a packaged file is one of these on
         * both platforms. Anything else, a relative path included, is not added, and an error is
         * logged.
         */
        public fun create(name: String, filePath: String): BugseeAttachment {
            return BugseeAttachment(name, filePath, null)
        }
    }
}