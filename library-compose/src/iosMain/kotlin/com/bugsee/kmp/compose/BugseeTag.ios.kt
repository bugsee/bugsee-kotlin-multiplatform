package com.bugsee.kmp.compose

import androidx.compose.ui.Modifier
import com.bugsee.kmp.compose.internal.BugseeTagElement

public actual fun Modifier.bugseeTag(tag: String): Modifier = this then BugseeTagElement(tag)
