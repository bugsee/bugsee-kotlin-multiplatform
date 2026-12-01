@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.bugsee.kmp.nsexception

import kotlinx.cinterop.ExperimentalForeignApi
import kotlin.concurrent.AtomicInt
import kotlin.concurrent.AtomicReference
import kotlin.experimental.ExperimentalNativeApi

private typealias BugseeSDK = swiftPMImport.com.bugsee.library.Bugsee

// Set once the hook is installed: every launch and relaunch with crash detection on asks for it,
// and a second hook would wrap the first, so one Kotlin crash would be logged twice.
private val hookInstalled = AtomicInt(0)

// 1 once a Kotlin crash has been logged: only the first one per process is.
private val kotlinCrashLogged = AtomicInt(0)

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
 * Hands [throwable] to [logUnhandled] unless a Kotlin crash was logged before. A Kotlin throwable
 * from building or logging the report is dropped: one leaving the hook would end the process with
 * it and skip the previous hook.
 */
internal fun logKotlinCrash(throwable: Throwable, logUnhandled: (BugseeNSException) -> Unit) {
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
