@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.bugsee.kmp.nsexception

import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.concurrent.AtomicInt
import kotlin.concurrent.AtomicReference
import kotlin.experimental.ExperimentalNativeApi

private typealias BugseeSDK = swiftPMImport.com.bugsee.library.Bugsee

// Set once the hook is installed: a second hook would wrap the first, so one Kotlin crash would be
// logged twice.
private val hookInstalled = AtomicInt(0)

// 1 while Kotlin crashes are logged to the SDK: the detectAndReportCrash of the launch or relaunch
// whose options the SDK runs with. The hook cannot be taken out once installed. With crash
// reporting off, the SDK does not store an unhandled exception and files it as a live crash report
// instead, so the hook must not log one then.
private val kotlinCrashReporting = AtomicInt(0)

// 1 once a Kotlin crash has been logged: only the first one per process is.
private val kotlinCrashLogged = AtomicInt(0)

/**
 * Turns the logging of Kotlin crashes on or off for the options the SDK is about to apply, and
 * installs the hook the first time it is turned on. Called before the SDK's launch or relaunch:
 * the SDK arms its crash handling inside the launch call, and its started block comes only once
 * capture has started, so a hook installed from there would miss a crash in between.
 */
internal fun setKotlinCrashReporting(on: Boolean) {
    if (on) setBugseeUnhandledExceptionHook()
    kotlinCrashReporting.value = if (on) 1 else 0
}

/**
 * Wraps the unhandled exception hook such that the provided hook is invoked
 * before the currently set unhandled exception hook is invoked. Only the first call per process
 * installs it; later calls do nothing.
 * Note: once the unhandled exception hook returns the program will be terminated.
 * @see setUnhandledExceptionHook
 * @see terminateWithUnhandledException
 */
internal fun setBugseeUnhandledExceptionHook() {
    if (!hookInstalled.compareAndSet(0, 1)) return

    val prevHook = AtomicReference<ReportUnhandledExceptionHook?>(null)
    val wrappedHook: ReportUnhandledExceptionHook = { throwable ->
        logKotlinCrash(throwable) { exception -> BugseeSDK.logUnhandledException(exception, null) }

        prevHook.value?.invoke(throwable)
        terminateWithUnhandledException(throwable)
    }

    prevHook.value = setUnhandledExceptionHook(wrappedHook)
}

/**
 * Hands [throwable] to [logUnhandled] when Kotlin crash reporting is on and no crash was logged
 * before. A Kotlin throwable from building or logging the report is dropped: one leaving the hook
 * would end the process with it and skip the previous hook.
 */
internal fun logKotlinCrash(throwable: Throwable, logUnhandled: (BugseeNSException) -> Unit) {
    if (kotlinCrashReporting.value == 0) return
    if (!kotlinCrashLogged.compareAndSet(0, 1)) return

    try {
        logUnhandled(BugseeNSException(throwable))
    } catch (_: Throwable) {
    }
}

/** Lets a test log another crash. */
internal fun resetKotlinCrashLoggedForTest() {
    kotlinCrashLogged.value = 0
}
