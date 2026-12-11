package com.bugsee.kmp.internal

/**
 * [error] as text, for a log line written while handling it. An app's exception can throw from
 * `toString`, and that would escape the catch block that is logging it.
 */
internal fun describeThrowable(error: Throwable): String =
    try {
        error.toString()
    } catch (ignored: Throwable) {
        error::class.simpleName ?: "Throwable"
    }

/**
 * Runs an app's completion callback of [call] (`launch`, `stop`, `relaunch`). A throwable it throws
 * is logged: it must not reach the native SDK, and on iOS it would terminate the app there.
 */
internal inline fun runAppCompletion(call: String, block: () -> Unit) {
    try {
        block()
    } catch (e: Throwable) {
        Logger.e("Bugsee", "$call: the completion callback threw", e)
    }
}
