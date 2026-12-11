@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@file:OptIn(ExperimentalTestApi::class)

package com.bugsee.kmp.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.bugsee.kmp.compose.internal.BugseeTagNode
import com.bugsee.kmp.compose.internal.BugseeTagRegistry
import com.bugsee.kmp.compose.internal.ComposeInternals
import com.bugsee.kmp.compose.internal.ComposeTreeAccess
import com.bugsee.kmp.compose.internal.ComposeViewHierarchy
import com.bugsee.kmp.compose.internal.VhNode
import com.bugsee.kmp.internal.BugseeManagedHierarchy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The Compose view hierarchy the KMP wrapper gives the iOS SDK ("vh"), on a real Compose runtime.
 *
 * scripts/test-compose-versions.sh runs this class linked against other Compose Multiplatform
 * versions than the library is compiled against: the LayoutNode tests then show whether the
 * internals still link, and the fallback tests that the app neither crashes nor loses the tree.
 */
class ComposeViewHierarchyIosTest {

    @AfterTest
    fun restoreInternals() {
        ComposeViewHierarchy.treeAccess = ComposeInternals
    }

    // ---- The full tree (compose-ui internals) ----

    @Test
    fun `the tree comes from the LayoutNodes and is named by tag then semantics then layout`() = runComposeUiTest {
        setContent {
            Column(Modifier.bugseeTag("Screen")) {
                BasicText("label", Modifier.testTag("label"))
                Box(Modifier.size(20.dp).clickable {})
                Row {
                    Spacer(Modifier.size(4.dp))
                    BasicText("x")
                }
            }
        }

        val tree = runOnIdle { ComposeViewHierarchy.capture() }

        assertNotNull(tree)
        assertEquals("layout_nodes", tree.options["mode"], "fallback reason: ${tree.options["fallback_reason"]}")
        val screen = tree.single { it.props["bugsee_tag"] == "Screen" }
        assertEquals("Screen", screen.className)
        assertEquals("Text", screen.single { it.props["test_tag"] == "label" }.className)
        assertNotNull(screen.firstOrNull { it.className == "Clickable" })
        val row = screen.single { it.className == "Row" }
        assertEquals(listOf("Spacer", "Text"), row.subitems.map { it.className })
        assertNotNull(screen.bounds)
    }

    @Test
    fun `a node clipped out of view is dropped with its subtree but a node without size is kept`() =
        runComposeUiTest {
            setContent {
                Box(Modifier.size(100.dp).bugseeTag("Root")) {
                    Box(Modifier.offset(x = 300.dp).size(50.dp).bugseeTag("OutOfView")) {
                        Box(Modifier.size(10.dp).bugseeTag("InsideOutOfView"))
                    }
                    Spacer(Modifier.height(10.dp).bugseeTag("NoWidth"))
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            assertEquals("layout_nodes", tree.options["mode"])
            assertNull(tree.firstOrNull { it.props["bugsee_tag"] == "OutOfView" })
            assertNull(tree.firstOrNull { it.props["bugsee_tag"] == "InsideOutOfView" })
            assertNotNull(tree.firstOrNull { it.props["bugsee_tag"] == "NoWidth" })
        }

    @Test
    fun `a progress range that can be set is a Slider and one that cannot is a ProgressIndicator`() =
        runComposeUiTest {
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.size(10.dp).semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(0.5f, 0f..1f)
                        setProgress { true }
                    })
                    Box(Modifier.size(10.dp).semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(0.5f, 0f..1f)
                    })
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            val root = tree.single { it.props["bugsee_tag"] == "Root" }
            assertEquals(listOf("Slider", "ProgressIndicator"), root.subitems.map { it.className })
        }

    @Test
    fun `semantics that only describe drawing do not make a node`() = runComposeUiTest {
        setContent {
            Column(Modifier.bugseeTag("Root")) {
                // An empty Box: Modifier.background's Shape semantics only, and a measure policy
                // with no class name to go by.
                Box(Modifier.size(10.dp).background(Color.Red))
                Box(Modifier.size(10.dp).background(Color.Red)) {
                    BasicText("x", Modifier.testTag("child"))
                }
            }
        }

        val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

        val root = tree.single { it.props["bugsee_tag"] == "Root" }
        assertEquals(listOf("Box"), root.subitems.map { it.className })
        assertNotNull(root.subitems.single().firstOrNull { it.props["test_tag"] == "child" })
        assertNull(tree.firstOrNull { it.className == "@Composable" && "test_tag" !in it.props })
    }

    @Test
    fun `a password field is secure and its subtree keeps its structure but not its tags`() =
        runComposeUiTest {
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.semantics { password() }.testTag("pin").bugseeTag("PinField")) {
                        BasicText("x", Modifier.testTag("inner").bugseeTag("Inner"))
                    }
                    BasicText("y", Modifier.testTag("visible"))
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            val root = tree.single { it.props["bugsee_tag"] == "Root" }
            val field = root.subitems.first()
            assertEquals(true, field.props["secure"])
            assertEquals("Box", field.className)
            assertEquals(listOf("Text"), field.subitems.map { it.className })
            assertEquals(true, field.subitems.single().props["secure"])
            for (withheld in listOf("PinField", "Inner", "pin", "inner")) {
                assertNull(tree.firstOrNull { withheld in it.props.values || it.className == withheld }, withheld)
            }
            val visible = tree.single { it.props["test_tag"] == "visible" }
            assertNull(visible.props["secure"])
        }

    @Test
    fun `content marked secure for the hierarchy keeps its structure but not its tags`() =
        runComposeUiTest {
            // What BugseeProtect does on iOS.
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.bugseeSecureHierarchy()) {
                        BasicText("1234", Modifier.testTag("card").bugseeTag("CardNumber"))
                    }
                    BasicText("y", Modifier.testTag("visible"))
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            assertEquals("layout_nodes", tree.options["mode"])
            val root = tree.single { it.props["bugsee_tag"] == "Root" }
            val protected = root.subitems.first()
            assertEquals(true, protected.props["secure"])
            assertEquals(listOf("Text"), protected.subitems.map { it.className })
            assertEquals(true, protected.subitems.single().props["secure"])
            for (withheld in listOf("CardNumber", "card")) {
                assertNull(tree.firstOrNull { withheld in it.props.values || it.className == withheld }, withheld)
            }
            assertNull(tree.single { it.props["test_tag"] == "visible" }.props["secure"])
        }

    @Test
    fun `a sensitive autofill content type is secure and so is a combined one but not others`() =
        runComposeUiTest {
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.semantics { contentType = ContentType.CreditCardNumber }.testTag("cc")) {
                        BasicText("x")
                    }
                    Box(Modifier.semantics { contentType = ContentType.EmailAddress + ContentType.Password }.testTag("login")) {
                        BasicText("x")
                    }
                    Box(Modifier.semantics { contentType = ContentType.Username }.testTag("user")) {
                        BasicText("x")
                    }
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            val (card, login, user) = tree.single { it.props["bugsee_tag"] == "Root" }.subitems
            assertEquals(true, card.props["secure"])
            assertEquals(true, login.props["secure"])
            assertNull(card.props["test_tag"])
            assertNull(login.props["test_tag"])
            assertNull(user.props["secure"])
            assertEquals("user", user.props["test_tag"])
        }

    @Test
    fun `a tag changed on an attached marker reaches the tree`() = runComposeUiTest {
        var tag by mutableStateOf("Before")
        setContent { Box(Modifier.size(20.dp).bugseeTag(tag)) }
        val marker = runOnIdle { BugseeTagRegistry.attached.single() }
        assertEquals("Before", runOnIdle { ComposeViewHierarchy.capture() }?.firstTag())

        tag = "After"

        val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })
        // The same node, updated in place (ModifierNodeElement.update), not a new one: what
        // reaches the tree is Compose's own semantics invalidation after the update.
        assertSame(marker, runOnIdle { BugseeTagRegistry.attached.single() })
        assertEquals("layout_nodes", tree.options["mode"])
        assertEquals("After", tree.firstTag())
        assertNull(tree.firstOrNull { it.props["bugsee_tag"] == "Before" || it.className == "Before" })
    }

    @Test
    fun `without a marker there is no tree`() = runComposeUiTest {
        setContent { BasicText("no marker") }

        assertNull(runOnIdle { ComposeViewHierarchy.capture() })
    }

    // ---- Internals that do not link: the markers-only fallback ----

    @Test
    fun `internals that do not link give the markers-only tree`() = runComposeUiTest {
        ComposeViewHierarchy.treeAccess = Unlinked
        setContent {
            Column(Modifier.bugseeTag("Screen")) {
                Box(Modifier.size(20.dp).bugseeTag("Child"))
                BasicText("not a marker")
            }
        }

        val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

        assertEquals("markers", tree.options["mode"])
        assertTrue("IrLinkageError" in tree.options["fallback_reason"].toString(), tree.options.toString())
        val screen = tree.single { it.props["bugsee_tag"] == "Screen" }
        assertEquals(listOf("Child"), screen.subitems.map { it.className })
        assertNotNull(screen.subitems.single().bounds)
    }

    @Test
    fun `the markers-only tree drops a marker clipped out of view`() = runComposeUiTest {
        ComposeViewHierarchy.treeAccess = Unlinked
        setContent {
            Box(Modifier.size(100.dp).bugseeTag("Root")) {
                Box(Modifier.offset(x = 300.dp).size(50.dp).bugseeTag("OutOfView"))
            }
        }

        val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

        assertEquals("markers", tree.options["mode"])
        assertNotNull(tree.firstOrNull { it.props["bugsee_tag"] == "Root" })
        assertNull(tree.firstOrNull { it.props["bugsee_tag"] == "OutOfView" })
    }

    @Test
    fun `the markers-only tree withholds the tags of markers inside content marked secure`() =
        runComposeUiTest {
            ComposeViewHierarchy.treeAccess = Unlinked
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.bugseeSecureHierarchy()) {
                        Box(Modifier.size(10.dp).bugseeTag("Inside"))
                    }
                    Box(Modifier.size(10.dp).bugseeTag("Outside"))
                }
            }

            val tree = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            assertEquals("markers", tree.options["mode"])
            val root = tree.single { it.props["bugsee_tag"] == "Root" }
            assertEquals(listOf("@Composable", "Outside"), root.subitems.map { it.className })
            assertEquals(true, root.subitems.first().props["secure"])
            assertNull(tree.firstOrNull { "Inside" in it.props.values || it.className == "Inside" })
        }

    @Test
    fun `a tag on the same element inside the secure mark is withheld in both trees`() =
        runComposeUiTest {
            // BugseeProtect(modifier = Modifier.bugseeTag(...)): the mark goes outside the app's
            // modifier, so the tag is an inner node of the same LayoutNode.
            setContent {
                Column(Modifier.bugseeTag("Root")) {
                    Box(Modifier.bugseeSecureHierarchy().then(Modifier.size(20.dp).bugseeTag("CardForm")))
                }
            }

            val full = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })
            ComposeViewHierarchy.treeAccess = Unlinked
            val markers = assertNotNull(runOnIdle { ComposeViewHierarchy.capture() })

            for (tree in listOf(full, markers)) {
                val node = tree.single { it.props["bugsee_tag"] == "Root" }.subitems.single()
                assertEquals(true, node.props["secure"], tree.options.toString())
                assertNull(tree.firstOrNull { "CardForm" in it.props.values || it.className == "CardForm" })
            }
            assertEquals("layout_nodes", full.options["mode"])
            assertEquals("markers", markers.options["mode"])
        }

    @Test
    fun `the capture installed for the SDK's vh request gives the fallback tree when internals do not link`() =
        runComposeUiTest {
            ComposeViewHierarchy.treeAccess = Unlinked
            setContent { Box(Modifier.size(20.dp).bugseeTag("Screen")) }

            val answer = assertNotNull(runOnIdle { requestViewHierarchy() })
            assertTrue("\"mode\":\"markers\"" in answer, answer)
            assertTrue("\"bugsee_tag\":\"Screen\"" in answer, answer)
        }

    // ---- Whatever the Compose version: no crash, and some tree ----

    @Test
    fun `the capture installed for the SDK's vh request answers with a tree`() = runComposeUiTest {
        setContent {
            Column(Modifier.bugseeTag("Screen")) {
                BasicText("label")
                Box(Modifier.size(20.dp).clickable {})
            }
        }

        val answer = assertNotNull(runOnIdle { requestViewHierarchy() })
        // Read by scripts/test-compose-versions.sh.
        val mode = Regex("\"mode\":\"(\\w+)\"").find(answer)?.groupValues?.get(1)
        val reason = Regex("\"fallback_reason\":\"([^\"]*)\"").find(answer)?.groupValues?.get(1)
        println("BUGSEE_COMPOSE_VH mode=$mode reason=${reason ?: "-"}")
        assertTrue(mode == "layout_nodes" || mode == "markers", answer)
        assertTrue("\"bugsee_tag\":\"Screen\"" in answer, answer)
    }

    /**
     * What the main library's wrapper adapter calls for the SDK's "vh" request: installed by the
     * first marker attached. The adapter's own guarantees (catch-all, one answer, main thread) are
     * tested in :library (BugseeWrapperAdapterIosTest).
     */
    private fun requestViewHierarchy(): String? {
        val capture = assertNotNull(BugseeManagedHierarchy.capture, "installed by the first marker attached")
        return capture()
    }

    /** compose-ui internals as klib partial linkage leaves them when they changed: every use throws. */
    private object Unlinked : ComposeTreeAccess {
        private fun unlinked(): Nothing = throw kotlin.internal.IrLinkageError("simulated: no function found")

        override fun rootOf(marker: BugseeTagNode): Any = unlinked()
        override fun children(layoutNode: Any): List<Any> = unlinked()
        override fun measurePolicy(layoutNode: Any): Any = unlinked()
        override fun semantics(layoutNode: Any): SemanticsConfiguration? = unlinked()
    }
}

private fun VhNode.firstOrNull(predicate: (VhNode) -> Boolean): VhNode? {
    if (predicate(this)) return this
    for (child in subitems) child.firstOrNull(predicate)?.let { return it }
    return null
}

private fun VhNode.firstTag(): Any? = firstOrNull { "bugsee_tag" in it.props }?.props?.get("bugsee_tag")

private fun VhNode.single(predicate: (VhNode) -> Boolean): VhNode {
    val found = mutableListOf<VhNode>()
    fun visit(node: VhNode) {
        if (predicate(node)) found += node
        node.subitems.forEach(::visit)
    }
    visit(this)
    return found.singleOrNull() ?: fail("expected one matching node, found ${found.size} in ${toJson()}")
}
