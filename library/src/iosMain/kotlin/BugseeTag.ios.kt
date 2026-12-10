package com.bugsee.kmp

import androidx.compose.ui.Modifier
import com.bugsee.kmp.internal.compose.BugseeTagElement

public actual fun Modifier.bugseeTag(tag: String): Modifier = this then BugseeTagElement(tag)
