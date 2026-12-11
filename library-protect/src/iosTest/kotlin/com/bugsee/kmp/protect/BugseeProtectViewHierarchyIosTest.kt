package com.bugsee.kmp.protect

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.uikit.LocalUIView
import com.bugsee.kmp.compose.bugseeTag
import com.bugsee.kmp.internal.BugseeInternalApi
import com.bugsee.kmp.internal.BugseeManagedHierarchy
import kotlinx.cinterop.ExperimentalForeignApi
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIView
import platform.UIKit.UIWindow
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** BugseeProtect's content in the iOS view hierarchy (bugsee-kotlin-multiplatform-compose). */
@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class, BugseeInternalApi::class, ExperimentalForeignApi::class)
class BugseeProtectViewHierarchyIosTest {

    @Test
    fun `the content of BugseeProtect is secure in the view hierarchy and sends no tags`() =
        runComposeUiTest {
            // BugseeProtect puts its overlay into LocalUIView, which a test scene does not provide.
            // The view is in a window, as in an app: the walk skips a composition whose host view
            // is not in one (a hidden screen).
            val window = UIWindow(frame = CGRectMake(0.0, 0.0, 400.0, 800.0))
            val hostView = UIView(frame = window.bounds)
            window.addSubview(hostView)
            setContent {
                CompositionLocalProvider(LocalUIView provides hostView) {
                    Column(Modifier.bugseeTag("Screen")) {
                        BugseeProtect {
                            BasicText("4111 1111 1111 1111", Modifier.testTag("card").bugseeTag("CardNumber"))
                        }
                        // A tag on BugseeProtect itself is inside the mark too.
                        BugseeProtect(modifier = Modifier.bugseeTag("CardForm")) {
                            BasicText("12/30")
                        }
                        BasicText("visible", Modifier.testTag("visible"))
                    }
                }
            }

            val tree = runOnIdle { assertNotNull(BugseeManagedHierarchy.capture).invoke() }

            assertNotNull(tree)
            assertTrue("\"mode\":\"layout_nodes\"" in tree, tree)
            assertTrue("\"bugsee_tag\":\"Screen\"" in tree, tree)
            assertTrue("\"secure\":true" in tree, tree)
            assertFalse("CardNumber" in tree, tree)
            assertFalse("CardForm" in tree, tree)
            assertFalse("\"test_tag\":\"card\"" in tree, tree)
            assertFalse("4111" in tree, tree)
            assertTrue("\"test_tag\":\"visible\"" in tree, tree)
        }
}
