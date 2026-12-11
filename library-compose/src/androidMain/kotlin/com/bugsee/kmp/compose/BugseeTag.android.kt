package com.bugsee.kmp.compose

import androidx.compose.ui.Modifier
import com.bugsee.library.compose.bugseeTag as sdkBugseeTag

// The Android SDK walks Compose itself and reads its own BugseeTagKey, so the tag must be set
// through the SDK's modifier, not a key of this library's.
public actual fun Modifier.bugseeTag(tag: String): Modifier = this.sdkBugseeTag(tag)
