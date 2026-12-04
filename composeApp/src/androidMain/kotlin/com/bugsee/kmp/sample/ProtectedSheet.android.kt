package com.bugsee.kmp.sample

import androidx.compose.runtime.Composable

// The check is about a UIKit sheet moving Compose content, which Android does not have.
@Composable
actual fun rememberProtectedSheetPresenter(): (() -> Unit)? = null
