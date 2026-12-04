package com.bugsee.kmp.sample

import androidx.compose.runtime.Composable

/**
 * Returns an action that presents a page sheet whose Compose content has a line wrapped in
 * BugseeProtect, to check in the report video that the line stays hidden while UIKit moves the
 * sheet; `null` where there is no such sheet. iOS only.
 */
@Composable
expect fun rememberProtectedSheetPresenter(): (() -> Unit)?
