package com.bugsee.kmp.internal

/**
 * The tree the iOS SDK asks the wrapper for on every view hierarchy capture (data request "vh")
 * and stores as `managed` in the report's view tree, for UI the SDK's own walk cannot look into.
 *
 * bugsee-kotlin-multiplatform-compose sets [capture] when the first `Modifier.bugseeTag` is
 * attached, and answers with the Compose tree on screen. Without it the wrapper answers nothing.
 * The wrapper adapter calls [capture] on the main thread, under a catch-all, and passes its answer
 * to the SDK once.
 */
@BugseeInternalApi
public object BugseeManagedHierarchy {
    /** Set and read on the main thread, where the SDK's request and Compose run. */
    public var capture: (() -> String?)? = null
}
