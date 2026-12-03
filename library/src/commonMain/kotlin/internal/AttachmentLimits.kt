package com.bugsee.kmp.internal

/**
 * The largest attachment the native SDKs keep, in bytes: 3 MB (bugsee/specs#86). iOS:
 * `BGSReportMaxAttachmentBytes` (bugsee/bugsee-cocoa#354); Android: `IssueReport.MAX_ATTACHMENT_BYTES`
 * (bugsee/bugsee-android#867). The wrapper checks it itself, so that it does not read or copy an
 * attachment the SDK would drop.
 */
internal const val MAX_ATTACHMENT_BYTES: Long = 3L * 1024 * 1024

/**
 * Returns whether an attachment of [size] bytes is within [MAX_ATTACHMENT_BYTES], and logs a warning
 * when it is not.
 */
internal fun fitsAttachmentSizeLimit(tag: String, name: String, size: Long): Boolean {
    if (size <= MAX_ATTACHMENT_BYTES) return true
    Logger.w(tag, "attachment '$name' is $size bytes, over the limit of $MAX_ATTACHMENT_BYTES bytes, so it is not added")
    return false
}

/**
 * The error logged for an attachment whose path is neither absolute nor a URI the platform reads:
 * a relative path is not resolved on either platform, so the same code attaches the same files.
 */
internal fun unsupportedAttachmentPath(name: String, filePath: String): String =
    "attachment '$name': '$filePath' is not an absolute path or a supported URI, so it is not added; " +
        "pass an absolute path or a file:// URI (a relative path is not resolved)"
