/// BugseeProtect.ios.kt
///
/// Created by Denis Sheikherev on 08.04.2026.
///

package com.bugsee.kmp.protect

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.uikit.LocalUIView
import com.bugsee.kmp.Bugsee
import com.bugsee.kmp.compose.bugseeSecureHierarchy
import com.bugsee.kmp.internal.BugseeInternalApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIColor
import platform.UIKit.UIScreen
import platform.UIKit.UIView

// Usage:
/*
setContent {
    BugseeProtect {
        Text(text = "Confidential.")
    }
}
*/

// The overlay is a subview of the view that hosts the Compose content (LocalUIView), with a frame
// in that view's coordinates, which are Compose's root coordinates: the content's bounds in the
// root, in pixels, over the screen scale, as Compose places its own UIKit interop views. UIKit then
// moves it with the content, as in a sheet presentation, and the SDK sees the animation of its
// superviews and blurs or skips those frames rather than record the content sharp at a stale place.
// It is also in the content's window, whichever window that is.
@OptIn(ExperimentalForeignApi::class, ExperimentalComposeUiApi::class, BugseeInternalApi::class)
@Composable
public actual fun BugseeProtect(
    modifier: Modifier,
    placeMainContent: Boolean,
    content: @Composable () -> Unit
) {
    val hostView = LocalUIView.current
    val overlayView = remember {
        UIView().apply {
            opaque = false
            backgroundColor = UIColor.clearColor
            alpha = 0.0
            userInteractionEnabled = false
        }
    }

    DisposableEffect(hostView) {
        hostView.addSubview(overlayView)
        Bugsee.addSecureView(overlayView)

        onDispose {
            Bugsee.removeSecureView(overlayView)
            overlayView.removeFromSuperview()
        }
    }

    Box(
        // The overlay hides the pixels; the view hierarchy walk cannot see it, so the content is
        // also marked secure there (its tags are not sent). Outside the app's modifier, so that a
        // tag in it is inside the mark too: the markers-only fallback looks for it among a
        // marker's outer nodes.
        modifier = Modifier.bugseeSecureHierarchy().then(modifier).onGloballyPositioned { coordinates ->
            // Layout pixels are screen pixels, whatever LocalDensity an app provides.
            val scale = (hostView.window?.screen ?: UIScreen.mainScreen).scale
            val bounds = coordinates.findRootCoordinates().localBoundingBoxOf(coordinates, clipBounds = false)
            overlayView.setFrame(
                CGRectMake(
                    bounds.left.toDouble() / scale,
                    bounds.top.toDouble() / scale,
                    bounds.width.toDouble() / scale,
                    bounds.height.toDouble() / scale
                )
            )
            Bugsee.addSecureView(overlayView)
        }
    ) {
        if (placeMainContent) {
            content()
        }
    }
}
