package com.bugsee.kmp.compose

import androidx.compose.ui.Modifier

/**
 * Names this composable in the view hierarchy Bugsee attaches to reports and records on
 * [com.bugsee.kmp.Bugsee.captureViewHierarchy]. On iOS it also puts the Compose content it is in
 * into that hierarchy.
 *
 * Part of `bugsee-kotlin-multiplatform-compose`, for apps whose UI is Compose Multiplatform; it
 * needs `bugsee-kotlin-multiplatform` as well. Apps with native UI (Android views, UIKit, SwiftUI)
 * do not need it: the native SDKs capture their hierarchy.
 *
 * - Android: the Android SDK walks Compose content by itself, tagged or not; the tag names the
 *   node (`bugsee_tag`). This is the SDK's own `bugseeTag` from `bugsee-android-compose`. Android
 *   SDK 7.7.0 does not send tags of the content of a Dialog, which is a window of its own.
 * - iOS: Compose Multiplatform draws into one UIView, which the iOS SDK cannot look into. This
 *   artifact adds the Compose tree of every composition on screen that has at least one
 *   `bugseeTag`; a composition without one is not in the hierarchy. A Dialog is a composition of
 *   its own, so tag its content as well. Tag the root of each screen, for example
 *   `ComposeUIViewController { Box(Modifier.bugseeTag("App")) { App() } }`.
 *
 * A node is named by its tag, then by what its semantics say it is (Button, Text, TextField, ...),
 * then by its layout (Column, Row, Box, ...). The text of Text and TextField is not captured.
 * Neither this tag nor a test tag is sent inside a password field, a field with a sensitive
 * autofill content type (password, credit card) or `BugseeProtect`, on both platforms. On iOS,
 * when the app's Compose Multiplatform version differs in the internals this artifact reads, the
 * tree holds only the tagged composables: their tags are still withheld inside `BugseeProtect`,
 * but sent inside password and content type fields.
 *
 * @param tag the name to show, typically the composable function's name.
 */
public expect fun Modifier.bugseeTag(tag: String): Modifier
