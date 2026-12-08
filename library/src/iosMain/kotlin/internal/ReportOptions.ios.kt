package com.bugsee.kmp.internal

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFNumberSInt64Type
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.posix.int64_tVar
import swiftPMImport.com.bugsee.library.BugseeReportOptionDomain
import swiftPMImport.com.bugsee.library.BugseeReportOptionSkipFrames
import swiftPMImport.com.bugsee.library.BugseeReportOptionVideoIncluded

/**
 * The per-call options of iOS SDK 7.2.0 (`BugseeReportOption*`) for `+uploadWithSummary:…options:`
 * and `+logException:options:completion:`: `videoIncluded` only when [includeVideo] is false (the
 * SDK includes the video by default), and the [domain] and [skipFrames] of `logException`.
 *
 * The SDK takes `videoIncluded` only as one of the two `CFBoolean` singletons, compared by identity,
 * and ignores any other value with a warning. A `false` put into a Kotlin map does not reach
 * Objective-C as that singleton, not even the result of `NSNumber.numberWithBool(false)`:
 * NSJSONSerialization writes it as `0`, not `false` (ReportOptionsIosTest). So the dictionary is
 * built with Core Foundation, where `kCFBooleanFalse` stays itself, and Kotlin/Native passes that
 * dictionary back to Objective-C as it is.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun sdkReportOptions(
    includeVideo: Boolean,
    domain: String? = null,
    skipFrames: Int? = null
): Map<Any?, *> {
    val dictionary = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
    // The dictionary retains what it holds, so a reference created here ([owned]) is released after.
    fun put(key: String, value: CFTypeRef?, owned: Boolean = true) {
        val cfKey = CFBridgingRetain(key)
        CFDictionarySetValue(dictionary, cfKey, value)
        CFRelease(cfKey)
        if (owned) CFRelease(value)
    }
    if (!includeVideo) put(BugseeReportOptionVideoIncluded, kCFBooleanFalse, owned = false)
    domain?.let { put(BugseeReportOptionDomain, CFBridgingRetain(it)) }
    skipFrames?.let {
        val number = memScoped {
            val value = alloc<int64_tVar>()
            value.value = it.toLong()
            CFNumberCreate(null, kCFNumberSInt64Type, value.ptr)
        }
        put(BugseeReportOptionSkipFrames, number)
    }
    @Suppress("UNCHECKED_CAST")
    return CFBridgingRelease(dictionary) as Map<Any?, *>
}
