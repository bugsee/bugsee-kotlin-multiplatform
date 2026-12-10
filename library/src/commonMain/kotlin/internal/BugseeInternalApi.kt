package com.bugsee.kmp.internal

/**
 * Marks API that Bugsee's own artifacts use to work together (for example
 * bugsee-kotlin-multiplatform-compose with this library). It is not for apps and may change in
 * any release.
 */
@RequiresOptIn(
    message = "Used by Bugsee's own artifacts; not for apps, and it may change in any release.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
public annotation class BugseeInternalApi
