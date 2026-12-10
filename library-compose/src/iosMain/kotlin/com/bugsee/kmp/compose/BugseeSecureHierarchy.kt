package com.bugsee.kmp.compose

import androidx.compose.ui.Modifier
import com.bugsee.kmp.compose.internal.BugseeSecureElement
import com.bugsee.kmp.internal.BugseeInternalApi

/**
 * Makes this composable's subtree secure in the view hierarchy the iOS walk builds: its structure
 * is kept, its tags and test tags are not sent. bugsee-kotlin-multiplatform-protect's
 * `BugseeProtect` uses it on iOS, where it hides the content's pixels with an overlay view the walk
 * cannot see; on Android it uses the SDK's `bugseeSecure()`, which the Android walker reads.
 */
@BugseeInternalApi
public fun Modifier.bugseeSecureHierarchy(): Modifier = this then BugseeSecureElement
